#!/bin/bash
# Run inside Debian by tools/smoke/run-matrix.sh, typed into the app's own terminal (so
# it goes through the app's proot, PTY and shell). One line per check in
# /root/.slayer-smoke/result.txt: PASS/FAIL/SKIP/INFO <check> [details], then END.
dir=/root/.slayer-smoke
out=$dir/result.txt
tmp=$out.tmp
: > "$tmp"
pass() { echo "PASS $1" >> "$tmp"; }
fail() { echo "FAIL $1 ${2:-}" >> "$tmp"; }
skip() { echo "SKIP $1 ${2:-}" >> "$tmp"; }
check() { local name=$1; shift; if "$@" > /dev/null 2>&1; then pass "$name"; else fail "$name"; fi; }

# apt resolves its status file with realpath(3): on Android 8 x86_64 this needs the
# patched proot (readlink(2) is blocked there).
check debian-realpath realpath /var/lib/dpkg/status
check apt-works apt-cache policy bash

if command -v gcc > /dev/null; then
    printf '#include <stdio.h>\nint main(void) { puts("smoke-c"); return 0; }\n' > /tmp/slayer-smoke.c
    if gcc /tmp/slayer-smoke.c -o /tmp/slayer-smoke 2> /dev/null && [ "$(/tmp/slayer-smoke)" = smoke-c ]; then pass gcc-build-run; else fail gcc-build-run; fi
else
    skip gcc-build-run "gcc not installed"
fi
if command -v python3 > /dev/null; then
    [ "$(python3 -c 'print(6 * 7)')" = 42 ] && pass python-runs || fail python-runs
else
    skip python-runs "python3 not installed"
fi

# alarm() returns the seconds the previous alarm had left (on Android 8 x86_64 proot
# runs it as setitimer and sets that result itself).
if command -v perl > /dev/null; then
    perl -e 'alarm(5); my $left = alarm(0); print(($left >= 4 && $left <= 5) ? "PASS alarm-result\n" : "FAIL alarm-result left=$left\n")' >> "$tmp" 2>&1
else
    skip alarm-result "perl not installed"
fi

# x86_64 only (the numbers are x86_64's; arm64 has none of these legacy syscalls): the
# ones glibc calls that Android 8.0's seccomp blocks, which proot restarts as their
# modern equivalents (fork as clone, by proot's own code). Elsewhere they simply work.
if [ "$(uname -m)" = x86_64 ] && command -v perl > /dev/null; then
    perl -e '
        my ($b, $p) = ("\0" x 256, "/proc/self/exe");
        my $r = syscall(89, $p, $b, 256);
        print(($r > 0 && substr($b, 0, $r) =~ m{/perl}) ? "PASS syscall-readlink\n" : "FAIL syscall-readlink $!\n");
        my $c = "/tmp/slayer-smoke.creat";
        $r = syscall(85, $c, 0644); print($r >= 0 ? "PASS syscall-creat\n" : "FAIL syscall-creat $!\n"); unlink $c;
        my $f = "/tmp/slayer-smoke.fifo";
        $r = syscall(133, $f, 0010644, 0); print(($r == 0 && -p $f) ? "PASS syscall-mknod\n" : "FAIL syscall-mknod $!\n"); unlink $f;
        $r = syscall(213, 1); print($r >= 0 ? "PASS syscall-epoll_create\n" : "FAIL syscall-epoll_create $!\n");
        $r = syscall(253); print($r >= 0 ? "PASS syscall-inotify_init\n" : "FAIL syscall-inotify_init $!\n");
        $r = syscall(284, 0); print($r >= 0 ? "PASS syscall-eventfd\n" : "FAIL syscall-eventfd $!\n");
        my $m = "\0" x 8; $r = syscall(282, -1, $m, 8); print($r >= 0 ? "PASS syscall-signalfd\n" : "FAIL syscall-signalfd $!\n");
        my $u = "/tmp/slayer-smoke.utime"; open(my $h, ">", $u); close($h);
        my $t = pack("q4", 1000000000, 0, 1000000001, 0); $r = syscall(261, -100, $u, $t);
        print(($r == 0 && (stat $u)[9] == 1000000001) ? "PASS syscall-futimesat\n" : "FAIL syscall-futimesat $!\n"); unlink $u;
        $r = syscall(57); syscall(60, 7) if $r == 0;
        print(($r > 0 && waitpid($r, 0) == $r && $? >> 8 == 7) ? "PASS syscall-fork\n" : "FAIL syscall-fork $!\n");
        $SIG{ALRM} = sub {}; alarm(1); my $s = syscall(34);
        print("INFO pause " . ($s < 0 && $!{ENOSYS} ? "is blocked here (ENOSYS)" : "works") . "\n"); alarm(0);
    ' >> "$tmp" 2>&1
fi

echo END >> "$tmp"
mv "$tmp" "$out"
