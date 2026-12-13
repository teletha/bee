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
import bee.Task;
import psychopath.File;
import psychopath.Locator;

class RunTest extends AbstractTaskTest {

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
