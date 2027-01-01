package com.slayereditor.app.ui.editor

import org.junit.Assert.assertTrue
import org.junit.Test

class CodeTemplatesTest {

    private fun t(name: String, tool: String, ext: String) = CodeTemplates.templateFor(name, tool, ext)

    @Test fun rustByExtension() {
        assertTrue(t("", "", "rs").contains("fn main()"))
    }

    @Test fun rustByTool() {
        assertTrue(t("MyLang", "rustc", "").contains("fn main()"))
    }

    @Test fun rustByName() {
        assertTrue(t("Rust", "", "").contains("fn main()"))
    }

    @Test fun theReportedBugRustNoLongerFallsBackToBash() {
        // Before: a custom language "Rust"/"rustc" got a bash echo. Now it is Rust.
        val tpl = t("Rust", "rustc", "rs")
        assertTrue(tpl.contains("println!"))
        assertTrue(!tpl.contains("echo"))
    }

    @Test fun go() {
        assertTrue(t("Go", "go", "go").contains("package main"))
    }

    @Test fun pythonVersionSuffixOnTool() {
        assertTrue(t("", "python3", "").contains("print(\"Hello, World!\")"))
    }

    @Test fun javaExtension() {
        // Non-public class so javac works whatever the file is named.
        assertTrue(t("", "", "java").contains("class Main"))
        assertTrue(t("", "", "java").contains("public static void main"))
    }

    @Test fun rubyPerlLuaPhp() {
        assertTrue(t("", "ruby", "").contains("puts"))
        assertTrue(t("", "perl", "").contains("print"))
        assertTrue(t("", "lua", "").contains("print("))
        assertTrue(t("", "php", "").contains("<?php"))
    }

    @Test fun kotlinAndSwiftAndHaskell() {
        assertTrue(t("", "", "kt").contains("fun main()"))
        assertTrue(t("Swift", "", "").contains("print(\"Hello, World!\")"))
        assertTrue(t("", "runghc", "").contains("putStrLn"))
    }

    @Test fun extensionWinsOverTool() {
        // A ".py" file whose tool someone typed as "bash" still gets Python.
        assertTrue(t("", "bash", "py").contains("print(\"Hello, World!\")"))
    }

    @Test fun shellFallbackForKnownShells() {
        assertTrue(t("", "bash", "").contains("#!/bin/bash"))
        assertTrue(t("", "zsh", "").contains("#!/bin/zsh"))
    }

    @Test fun awkMakeSedPowershell() {
        assertTrue(t("", "awk", "").contains("BEGIN"))
        assertTrue(t("", "make", "").contains("@echo"))
        assertTrue(t("", "pwsh", "").contains("Write-Host"))
    }

    @Test fun unknownToolFallsBackToEcho() {
        assertTrue(t("Whatever", "frobnicate", "xyz").contains("echo \"Hello, World!\""))
    }

    @Test fun cAndCppStillWork() {
        assertTrue(t("", "gcc", "c").contains("#include <stdio.h>"))
        assertTrue(t("", "g++", "cpp").contains("#include <iostream>"))
    }
}
