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

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import bee.Fail;

class ExeTest {

    @TempDir
    Path projectRoot;

    private final Exe.Config config = new Exe.Config();

    @Test
    void iconIsOptional() {
        assert config.resolveIcon(projectRoot) == null;
    }

    @Test
    void resolveRelativeIconFromProjectRoot() throws IOException {
        Path icon = Files.createFile(Files.createDirectory(projectRoot.resolve("app assets")).resolve("App.ICO"));
        config.icon = Path.of("app assets", "App.ICO");

        assert config.resolveIcon(projectRoot).equals(icon);
    }

    @Test
    void acceptAbsoluteIcon() throws IOException {
        Path icon = Files.createFile(projectRoot.resolve("app.ico"));
        config.icon = icon;

        assert config.resolveIcon(projectRoot.resolve("another-project")).equals(icon);
    }

    @Test
    void rejectMissingIcon() {
        config.icon = Path.of("missing.ico");

        Fail failure = assertThrows(Fail.class, () -> config.resolveIcon(projectRoot));
        assert failure.getMessage().contains(projectRoot.resolve(config.icon).toString());
    }

    @Test
    void rejectNonIcoFile() throws IOException {
        config.icon = Files.createFile(projectRoot.resolve("app.png"));

        assertThrows(Fail.class, () -> config.resolveIcon(projectRoot));
    }
}
