/*
 * Copyright (C) 2026 The BEE Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package bee.task;

import java.util.List;

import org.junit.jupiter.api.Test;

import bee.AbstractTaskTest;
import bee.Platform;
import bee.Task;
import bee.util.Process;
import psychopath.File;
import psychopath.Locator;

class RunTest extends AbstractTaskTest {

    @Test
    void create() throws Exception {
        project.source("App",
                "public static void main(String[] args) throws Exception {",
                "java.nio.file.Files.writeString(java.nio.file.Path.of(\"created.txt\"), System.getProperty(\"launcher.test\") + \":\" + String.join(\",\", args));",
                "}");
        String property = "yes please " + "x".repeat(2500);
        config(Run.class, run -> {
            run.args = List.of("run arg");
            run.params = List.of("-Dlauncher.test=" + property);
            run.java = Locator.directory(System.getProperty("java.home"));
        });

        // Old generated files must be left untouched.
        File oldLink = project.getRoot().file("run.lnk").text("old");
        File oldArguments = project.getRoot().file("run.args").text("old");

        File launcher = Task.by(Run.class).create();

        assert launcher.isPresent();

        if (Platform.isWindows()) {
            assert launcher.name().equals("app.lnk");
            assert oldLink.text().equals("old");
            assert oldArguments.text().equals("old");
            assert project.getRoot().file("run.bat").isAbsent();
            assert project.getRoot().file("run.vbs").isAbsent();
            assert project.getRoot().file("run.sh").isAbsent();

            // Start the application through the generated shortcut. The javaw process runs
            // asynchronously, so wait for the result file.
            Process.with().workingDirectory(project.getRoot()).run("cmd", "/c", "start", "", launcher.path());

            File result = project.getRoot().file("created.txt");
            for (int i = 0; i < 100 && result.isAbsent(); i++) {
                Thread.sleep(100);
            }
            assert result.isPresent();
            assert result.text().equals(property + ":run arg");
        } else {
            assert launcher.name().equals("run.sh");
            assert launcher.text().startsWith("#!/bin/sh");
            assert launcher.asJavaFile().canExecute();
            assert project.getRoot().file("run.vbs").isAbsent();
            assert project.getRoot().file("run.args").isAbsent();
        }
    }

    @Test
    void run() {
        project.source("App",
                "public static void main(String[] args) throws Exception {",
                "java.nio.file.Files.writeString(java.nio.file.Path.of(\"result.txt\"), String.join(\",\", args));",
                "}");
        config(Run.class, run -> {
            run.args = List.of("a", "b");
            run.java = Locator.directory(System.getProperty("java.home"));
        });

        Task.by(Run.class).run();

        File result = project.getRoot().file("result.txt");
        assert result.isPresent();
        assert result.text().equals("a,b");
    }
}
