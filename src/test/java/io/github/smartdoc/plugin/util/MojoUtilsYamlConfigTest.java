/*
 * smart-doc
 *
 * Copyright (C) 2018-2026 smart-doc
 *
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package io.github.smartdoc.plugin.util;

import io.github.smartdoc.model.ApiConfig;
import io.github.smartdoc.model.SourceCodePath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MojoUtils#parseConfig(String, String)}.
 * <p>
 * Only an explicit .yml/.yaml file name switches to the YAML parser. Every other name,
 * including .json, must keep the original Gson behaviour byte for byte.
 */
class MojoUtilsYamlConfigTest {

    @DisplayName("parses a .yml configuration into ApiConfig")
    @Test
    void parsesYmlConfiguration() {
        String yaml = "pathPrefix: /api\n"
                + "showAuthor: false\n"
                + "recursionLimit: 5\n"
                + "projectName: demo\n";

        ApiConfig config = MojoUtils.parseConfig(yaml, "smart-doc.yml");

        assertEquals("/api", config.getPathPrefix());
        assertFalse(config.isShowAuthor());
        assertEquals(5, config.getRecursionLimit());
        assertEquals("demo", config.getProjectName());
    }

    @DisplayName("parses a .yaml configuration and nested list fields")
    @Test
    void parsesYamlConfigurationWithNestedList() {
        String yaml = "sourceCodePaths:\n"
                + "  - path: src/main/java\n"
                + "    desc: main\n"
                + "  - path: target/generated-sources/annotations\n"
                + "    desc: generated\n";

        ApiConfig config = MojoUtils.parseConfig(yaml, "smart-doc.yaml");

        List<SourceCodePath> paths = config.getSourceCodePaths();
        assertNotNull(paths);
        assertEquals(2, paths.size());
        assertEquals("src/main/java", paths.get(0).getPath());
        assertEquals("generated", paths.get(1).getDesc());
    }

    @DisplayName("accepts upper case YAML extension")
    @Test
    void acceptsUpperCaseYamlExtension() {
        ApiConfig config = MojoUtils.parseConfig("projectName: upper\n", "SMART-DOC.YML");
        assertEquals("upper", config.getProjectName());
    }

    @DisplayName("keeps Gson defaults for fields absent from YAML")
    @Test
    void keepsGsonDefaultsForAbsentFields() {
        ApiConfig config = MojoUtils.parseConfig("projectName: minimal\n", "smart-doc.yml");

        assertEquals("minimal", config.getProjectName());
        // Defaults come from ApiConfig field initializers, just like the JSON path.
        assertTrue(config.isShowAuthor());
        assertEquals(7, config.getRecursionLimit());
    }

    @DisplayName("keeps the plain Gson path for .json and other names")
    @Test
    void keepsGsonPathForNonYamlNames() {
        String json = "{\"pathPrefix\":\"/json\",\"showAuthor\":false,\"recursionLimit\":5}";

        ApiConfig fromJson = MojoUtils.parseConfig(json, "smart-doc.json");
        ApiConfig fromYamlName = MojoUtils.parseConfig(json, "config.txt");

        assertEquals("/json", fromJson.getPathPrefix());
        assertFalse(fromJson.isShowAuthor());
        assertEquals(5, fromJson.getRecursionLimit());
        assertEquals("/json", fromYamlName.getPathPrefix());
    }

    @DisplayName("parses YAML boolean and numeric scalars into typed fields")
    @Test
    void parsesYamlScalarsIntoTypedFields() {
        String yaml = "coverOld: true\n"
                + "showAuthor: true\n"
                + "recursionLimit: 12\n";

        ApiConfig config = MojoUtils.parseConfig(yaml, "smart-doc.yml");

        assertTrue(config.isCoverOld());
        assertTrue(config.isShowAuthor());
        assertEquals(12, config.getRecursionLimit());
    }
}
