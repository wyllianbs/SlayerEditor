#include <jni.h>
#include <unistd.h>
#include <fcntl.h>
#include <stdlib.h>
#include <sys/ioctl.h>
#include <termios.h>
#include <signal.h>
#include <errno.h>
#include <string.h>
#include <sys/wait.h>
#include <sys/resource.h>
#include <sys/syscall.h>

#define UNUSED __attribute__((unused))
/* Size of the kernel's sigset_t (64 signals), as rt_sigaction/rt_sigprocmask expect. */
#define KERNEL_SIGSET_SIZE ((size_t)8)

extern char** environ;

static char* dup_jstring(JNIEnv* env, jstring value) {
    const char* chars = (*env)->GetStringUTFChars(env, value, NULL);
    char* copy = strdup(chars);
    (*env)->ReleaseStringUTFChars(env, value, chars);
    return copy;
}

static void free_strings(char** strings) {
    if (!strings) return;
    for (char** p = strings; *p; p++) free(*p);
    free(strings);
}

/* Length of the "NAME=" part, or 0 when there is no '='. */
static size_t env_name_length(const char* entry) {
    const char* eq = strchr(entry, '=');
    return eq ? (size_t)(eq - entry) + 1 : 0;
}

/*
 * The current environment with `extra` ("NAME=value") added or overriding.
 * Built before fork(): the child of a multi-threaded process may only call
 * async-signal-safe functions, so no malloc or JNI calls after the fork.
 */
static char** build_env(JNIEnv* env, jobjectArray extra) {
    jsize extraCount = (*env)->GetArrayLength(env, extra);
    size_t baseCount = 0;
    while (environ && environ[baseCount]) baseCount++;

    char** result = calloc(baseCount + (size_t)extraCount + 1, sizeof(char*));
    if (!result) return NULL;
    size_t n = 0;
    for (jsize i = 0; i < extraCount; i++) {
        jstring e = (jstring)(*env)->GetObjectArrayElement(env, extra, i);
        result[n++] = dup_jstring(env, e);
        (*env)->DeleteLocalRef(env, e);
    }
    for (size_t i = 0; i < baseCount; i++) {
        size_t nameLen = env_name_length(environ[i]);
        int overridden = 0;
        for (size_t j = 0; j < (size_t)extraCount && nameLen > 0; j++) {
            if (strncmp(result[j], environ[i], nameLen) == 0) { overridden = 1; break; }
        }
        if (!overridden) result[n++] = strdup(environ[i]);
    }
    result[n] = NULL;
    return result;
}

JNIEXPORT jint JNICALL
Java_com_slayereditor_app_engine_TerminalManager_createSubprocess(
    JNIEnv* env, jobject UNUSED thiz, jstring cmd, jobjectArray args, jobjectArray envp, jintArray processId,
    jint cols, jint rows) {

    int ptm = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (ptm < 0) return -1;
    if (grantpt(ptm) || unlockpt(ptm)) { close(ptm); return -2; }

    // The real size is set before the child exists: programs that read it at
    // start (apt's progress bar, vim, less) would otherwise draw for a wrong size.
    struct winsize ws = { .ws_row = (unsigned short)rows, .ws_col = (unsigned short)cols };
    ioctl(ptm, TIOCSWINSZ, &ws);

    char devname[64];
    if (ptsname_r(ptm, devname, sizeof(devname))) { close(ptm); return -3; }

    // Everything the child needs is prepared here, before fork().
    jsize argc = (*env)->GetArrayLength(env, args);
    char** argv = calloc((size_t)argc + 2, sizeof(char*));
    char** childEnv = build_env(env, envp);
    if (!argv || !childEnv) { free(argv); free_strings(childEnv); close(ptm); return -5; }
    argv[0] = dup_jstring(env, cmd);
    for (jsize i = 0; i < argc; i++) {
        jstring arg = (jstring)(*env)->GetObjectArrayElement(env, args, i);
        argv[i + 1] = dup_jstring(env, arg);
        (*env)->DeleteLocalRef(env, arg);
    }
    argv[argc + 1] = NULL;

    pid_t pid = fork();
    if (pid < 0) {
        free_strings(argv);
        free_strings(childEnv);
        close(ptm);
        return -4;
    }

    if (pid == 0) {
        // Child: async-signal-safe calls only.

        // The app's runtime blocks and ignores some signals (SIGPIPE is ignored, for
        // one), and a forked child keeps both through exec: `yes | head` then printed
        // "Broken pipe" instead of ending quietly. The shell starts with the defaults.
        //
        // With the raw system calls, not sigprocmask()/sigaction(): in an app those go
        // through ART's libsigchain, which logs (with a backtrace) when a signal ART
        // handles is reset, and logging in the child of a multi-threaded process can
        // deadlock it before exec. An all-zero kernel sigaction is SIG_DFL with no flags
        // and an empty mask, whatever the architecture's layout; the kernel's sigset_t
        // holds the 64 signals in 8 bytes.
        unsigned long none = 0;
        syscall(SYS_rt_sigprocmask, SIG_SETMASK, &none, NULL, KERNEL_SIGSET_SIZE);
        unsigned long dfl[4] = { 0, 0, 0, 0 };
        for (int sig = 1; sig < NSIG; sig++) {
            if (sig != SIGKILL && sig != SIGSTOP) syscall(SYS_rt_sigaction, sig, dfl, NULL, KERNEL_SIGSET_SIZE);
        }

        setsid();
        int pts = open(devname, O_RDWR);
        if (pts < 0) _exit(1);

        dup2(pts, 0);
        dup2(pts, 1);
        dup2(pts, 2);
        if (pts > 2) close(pts);

        // Nothing else of the app's (files, sockets, the binder) leaks into the shell.
        // A plain loop, not close_range(): older Androids' seccomp filter kills an app
        // process that makes a syscall it does not know.
        struct rlimit rl;
        long max = (getrlimit(RLIMIT_NOFILE, &rl) == 0 && rl.rlim_cur != RLIM_INFINITY) ? (long)rl.rlim_cur : 4096;
        if (max > 65536) max = 65536;
        for (long fd = 3; fd < max; fd++) close((int)fd);

        execvpe(argv[0], argv, childEnv);
        _exit(127);
    }

    free_strings(argv);
    free_strings(childEnv);
    jint* pids = (*env)->GetIntArrayElements(env, processId, NULL);
    pids[0] = pid;
    (*env)->ReleaseIntArrayElements(env, processId, pids, 0);
    return ptm;
}

JNIEXPORT jint JNICALL
Java_com_slayereditor_app_engine_TerminalManager_readFromPty(JNIEnv* env, jobject UNUSED thiz, jint fd, jbyteArray buffer) {
    jbyte* buf = (*env)->GetByteArrayElements(env, buffer, NULL);
    jsize len = (*env)->GetArrayLength(env, buffer);
    ssize_t n;
    // A signal landing on this thread interrupts read(): that is not the end of the
    // session (only EIO, once the shell has exited, is).
    do {
        n = read(fd, buf, (size_t)len);
    } while (n < 0 && errno == EINTR);
    (*env)->ReleaseByteArrayElements(env, buffer, buf, 0);
    return (jint)n;
}

JNIEXPORT jint JNICALL
Java_com_slayereditor_app_engine_TerminalManager_writeToPty(JNIEnv* env, jobject UNUSED thiz, jint fd, jbyteArray buffer) {
    jbyte* buf = (*env)->GetByteArrayElements(env, buffer, NULL);
    jsize len = (*env)->GetArrayLength(env, buffer);
    // A PTY takes a few KB at a time: write until everything is in, so a big paste
    // is not cut short.
    ssize_t total = 0;
    while (total < len) {
        ssize_t n = write(fd, buf + total, (size_t)(len - total));
        if (n < 0) {
            if (errno == EINTR) continue;
            if (errno == EAGAIN) { usleep(1000); continue; }
            break;
        }
        total += n;
    }
    (*env)->ReleaseByteArrayElements(env, buffer, buf, JNI_ABORT);
    return (jint)(total > 0 ? total : -1);
}

JNIEXPORT void JNICALL
Java_com_slayereditor_app_engine_TerminalManager_resizePty(JNIEnv* UNUSED env, jobject UNUSED thiz, jint fd, jint cols, jint rows) {
    struct winsize ws = { .ws_row = (unsigned short)rows, .ws_col = (unsigned short)cols };
    ioctl(fd, TIOCSWINSZ, &ws);
}

/*
 * True once [pid] has exited. WNOWAIT leaves it waitable: the reader thread reaps it
 * (waitPid). Reaping here would free the pid for reuse while that thread may still
 * wait on, or signal, the same number.
 */
static int exited(pid_t pid) {
    siginfo_t info;
    memset(&info, 0, sizeof(info));
    int r;
    do {
        r = waitid(P_PID, (id_t)pid, &info, WEXITED | WNOHANG | WNOWAIT);
    } while (r < 0 && errno == EINTR);
    if (r < 0) return errno == ECHILD;
    return info.si_pid == pid;
}

/* Up to [ms] milliseconds for [pid] to exit, checking every 20 ms. */
static int wait_exit(pid_t pid, int ms) {
    for (int waited = 0; waited < ms; waited += 20) {
        if (exited(pid)) return 1;
        usleep(20000);
    }
    return exited(pid);
}

/*
 * Ends a session. The child called setsid(), so its pid is also its process group:
 * signalling -pid reaches proot and everything it runs, not just proot. Each step
 * returns as soon as the process is gone, so a normal stop does not block.
 */
JNIEXPORT void JNICALL
Java_com_slayereditor_app_engine_TerminalManager_terminateProcess(JNIEnv* UNUSED env, jobject UNUSED thiz, jint pid) {
    if (pid <= 0) return;
    kill(-pid, SIGHUP);
    kill(pid, SIGHUP);
    if (wait_exit(pid, 200)) return;
    kill(-pid, SIGTERM);
    kill(pid, SIGTERM);
    if (wait_exit(pid, 200)) return;
    kill(-pid, SIGKILL);
    kill(pid, SIGKILL);
}

JNIEXPORT void JNICALL
Java_com_slayereditor_app_engine_TerminalManager_closePty(JNIEnv* UNUSED env, jobject UNUSED thiz, jint fd) {
    if (fd > 0) close(fd);
}

// Reaps the child so it does not linger as a zombie.
// Returns the pid when reaped (or already gone), 0 if it is still running.
JNIEXPORT jint JNICALL
Java_com_slayereditor_app_engine_TerminalManager_waitPid(JNIEnv* UNUSED env, jobject UNUSED thiz, jint pid, jboolean noHang) {
    int status;
    pid_t r;
    do {
        r = waitpid(pid, &status, noHang ? WNOHANG : 0);
    } while (r < 0 && errno == EINTR);
    if (r < 0) return pid; // ECHILD: nothing left to reap
    return r;
}

/* The terminal's foreground process group (the job running at the prompt), or -1. */
JNIEXPORT jint JNICALL
Java_com_slayereditor_app_engine_TerminalManager_foregroundGroup(JNIEnv* UNUSED env, jobject UNUSED thiz, jint fd) {
    if (fd <= 0) return -1;
    pid_t pgrp = tcgetpgrp(fd);
    return pgrp > 0 ? (jint)pgrp : -1;
}
