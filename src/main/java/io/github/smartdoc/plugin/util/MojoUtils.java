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

import com.google.gson.ExclusionStrategy;
import com.google.gson.FieldAttributes;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import io.github.smartdoc.model.*;
import io.github.smartdoc.plugin.constant.GlobalConstants;
import com.power.common.util.FileUtil;
import com.power.common.util.StringUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.project.*;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.util.*;

import static io.github.smartdoc.plugin.constant.GlobalConstants.FILE_SEPARATOR;

/**
 * @author xingzi 2019/12/07 21:19
 */
public class MojoUtils {

    /**
     * Gson Object
     */
    public final static Gson GSON = new GsonBuilder().addDeserializationExclusionStrategy(new ExclusionStrategy() {
        @Override
        public boolean shouldSkipField(FieldAttributes fieldAttributes) {
            return false;
        }

        @Override
        public boolean shouldSkipClass(Class<?> aClass) {
            return false;
        }
    }).create();

    /**
     * Build ApiConfig
     *
     * @param configFile       config file
     * @param projectName      project name
     * @param project          Maven project object
     * @param projectBuilder   ProjectBuilder
     * @param mavenSession     maven session
     * @param projectArtifacts project artifacts
     * @param increment        whether incrementally build the doc
     * @param log              maven plugin log
     * @return com.ly.doc.model.ApiConfig
     * @throws MojoExecutionException MojoExecutionException
     */
    public static ApiConfig buildConfig(File configFile, String projectName, MavenProject project, ProjectBuilder projectBuilder
            , MavenSession mavenSession, List<String> projectArtifacts, Boolean increment, Log log) throws MojoExecutionException {
        try {
            ClassLoader classLoader = ClassLoaderUtil.getRuntimeClassLoader(project);
            String data = FileUtil.getFileContent(new FileInputStream(configFile));
            ApiConfig apiConfig = parseConfig(data, configFile.getName());
            if (StringUtil.isEmpty(apiConfig.getCodePath())) {
                apiConfig.setCodePath(GlobalConstants.SOURCE_CODE_PATH);
            }
            apiConfig.setClassLoader(classLoader);
            List<ApiDataDictionary> apiDataDictionaries = apiConfig.getDataDictionaries();
            List<ApiErrorCodeDictionary> apiErrorCodes = apiConfig.getErrorCodeDictionaries();
            List<ApiConstant> apiConstants = apiConfig.getApiConstants();
            BodyAdvice responseBodyAdvice = apiConfig.getResponseBodyAdvice();
            BodyAdvice requestBodyAdvice = apiConfig.getRequestBodyAdvice();
            if (Objects.nonNull(apiErrorCodes)) {
                apiErrorCodes.forEach(
                        apiErrorCode -> {
                            String className = apiErrorCode.getEnumClassName();
                            apiErrorCode.setEnumClass(getClassByClassName(className, classLoader));
                        }
                );
            }
            if (Objects.nonNull(apiDataDictionaries)) {
                apiDataDictionaries.forEach(
                        apiDataDictionary -> {
                            String className = apiDataDictionary.getEnumClassName();
                            apiDataDictionary.setEnumClass(getClassByClassName(className, classLoader));
                        }
                );
            }
            if (Objects.nonNull(apiConstants)) {
                apiConstants.forEach(
                        apiConstant -> {
                            String className = apiConstant.getConstantsClassName();
                            apiConstant.setConstantsClass(getClassByClassName(className, classLoader));
                        }
                );
            }
            if (Objects.nonNull(responseBodyAdvice) && StringUtil.isNotEmpty(responseBodyAdvice.getClassName())) {
                responseBodyAdvice.setWrapperClass(getClassByClassName(responseBodyAdvice.getClassName(), classLoader));
            }
            if (Objects.nonNull(requestBodyAdvice) && StringUtil.isNotEmpty(requestBodyAdvice.getClassName())) {
                requestBodyAdvice.setWrapperClass(getClassByClassName(requestBodyAdvice.getClassName(), classLoader));
            }
            if (Objects.nonNull(increment)) {
                // overwrite smart-doc.json
                apiConfig.setIncrement(increment);
            }

            apiConfig.setBaseDir(project.getBasedir().getAbsolutePath());

            if (StringUtil.isEmpty(apiConfig.getProjectName()) && StringUtil.isEmpty(projectName)) {
                apiConfig.setProjectName(project.getName());
            } else if (StringUtil.isNotEmpty(apiConfig.getProjectName())
                    && "${project.artifactId}".equals(apiConfig.getProjectName())) {
                apiConfig.setProjectName(project.getArtifactId());
            } else if (StringUtil.isNotEmpty(projectName)) {
                apiConfig.setProjectName(projectName);
            }
            addSourcePaths(project, projectBuilder, mavenSession, apiConfig, projectArtifacts, log);
            return apiConfig;
        } catch (FileNotFoundException e) {
            e.printStackTrace();
            return null;
        }

    }

    /**
     * Deserialize the configuration content into {@link ApiConfig}.
     * <p>
     * When the file name ends with {@code .yml} or {@code .yaml} (case-insensitive), the
     * content is parsed as YAML and converted through a Gson JSON tree so that the same
     * field mapping and default values as JSON configuration are preserved. Any other
     * name, including {@code .json}, keeps the original plain Gson path.
     *
     * @param data     raw configuration content
     * @param fileName configuration file name, used to detect the format
     * @return the deserialized configuration
     */
    public static ApiConfig parseConfig(String data, String fileName) {
        if (fileName != null && isYamlFile(fileName)) {
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object loaded = yaml.load(data);
            JsonElement jsonTree = GSON.toJsonTree(loaded);
            return GSON.fromJson(jsonTree, ApiConfig.class);
        }
        return GSON.fromJson(data, ApiConfig.class);
    }

    /**
     * Check whether a file name declares the YAML format.
     *
     * @param fileName file name to check
     * @return true if the name ends with .yml or .yaml, ignoring case
     */
    private static boolean isYamlFile(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".yml") || lower.endsWith(".yaml");
    }

    /**
     * Obtain Class by class name
     *
     * @param className   class name
     * @param classLoader urls
     * @return Class
     */
    public static Class getClassByClassName(String className, ClassLoader classLoader) {
        if (StringUtils.isBlank(className)) {
            return null;
        }

        try {
            return classLoader.loadClass(className);
        } catch (ClassNotFoundException e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * addSourcePath
     */
    private static void addSourcePaths(MavenProject project, ProjectBuilder projectBuilder, MavenSession mavenSession, ApiConfig apiConfig,
                                       List<String> projectArtifacts, Log log) {
        // key is module's artifact name, value is module's path
        Map<String, String> modules = new HashMap<>(40);
        buildModules(project, projectBuilder, mavenSession, modules, apiConfig.getCodePath(), log);
        // Keep only the referenced dependency modules, preserving their iteration order.
        Map<String, String> referencedModules = new LinkedHashMap<>();
        modules.forEach((key, modulePath) -> projectArtifacts.forEach(artifactName -> {
            if (artifactName.equals(key)) {
                referencedModules.put(key, modulePath);
            }
        }));
        // The user configured source paths are additive and must survive the codePath
        // based derivation. Otherwise a project that also needs generated sources (for
        // example target/generated-sources/annotations) cannot be documented together
        // with its hand-written sources. See smart-doc-group/smart-doc#54.
        List<SourceCodePath> sourceCodePaths = mergeSourceCodePaths(project.getBasedir(),
                apiConfig.getCodePath(), apiConfig.getSourceCodePaths(), referencedModules.values());
        SourceCodePath[] codePaths = sourceCodePaths.toArray(new SourceCodePath[0]);
        List<String> artifacts = new ArrayList<>();
        for (Map.Entry<String, String> module : modules.entrySet()) {
            String artifactName = module.getKey().split(":")[1];
            artifacts.add(artifactName);
        }
        log.info("Artifacts that the current project depends on: " + GSON.toJson(artifacts));
        log.info("Smart-doc has loaded the source code path: " + GSON.toJson(sourceCodePaths)
                .replaceAll("\\\\", "/").replaceAll("//", "/"));

        apiConfig.setSourceCodePaths(codePaths);
    }

    /**
     * Merge the user configured source code paths with the paths derived from
     * {@code codePath} for every referenced module and for the current project.
     * <p>
     * The user configured paths are additive and take precedence in ordering: relative
     * entries are resolved against the project base directory so that they stay portable
     * across machines and modules, and all entries are de-duplicated by their normalized
     * absolute path. When no user path is configured the result is exactly the previous
     * behaviour (codePath derived paths only), so the default automatic source detection
     * stays intact.
     * @param basedir project base directory
     * @param codePath project source root, usually {@code src/main/java}
     * @param userPaths user configured source code paths, may be null or empty
     * @param modulePaths source paths derived from the referenced modules
     * @return merged and de-duplicated source code path list
     */
    static List<SourceCodePath> mergeSourceCodePaths(File basedir, String codePath,
            List<SourceCodePath> userPaths, Collection<String> modulePaths) {
        // LinkedHashMap keeps the configured order and de-duplicates by absolute path.
        Map<String, SourceCodePath> merged = new LinkedHashMap<>();
        if (Objects.nonNull(userPaths)) {
            for (SourceCodePath path : userPaths) {
                if (Objects.isNull(path) || StringUtil.isEmpty(path.getPath())) {
                    continue;
                }
                String userPath = path.getPath().replace("\\", "/");
                File file = new File(userPath);
                String absolutePath = file.isAbsolute() ? file.getAbsolutePath()
                        : new File(basedir, userPath).getAbsolutePath();
                merged.putIfAbsent(absolutePath,
                        SourceCodePath.builder().setPath(absolutePath).setDesc(path.getDesc()));
            }
        }
        if (Objects.nonNull(modulePaths)) {
            for (String modulePath : modulePaths) {
                if (StringUtil.isEmpty(modulePath)) {
                    continue;
                }
                String absolutePath = new File(modulePath).getAbsolutePath();
                merged.putIfAbsent(absolutePath, SourceCodePath.builder().setPath(modulePath));
            }
        }
        String currentPath = basedir + FILE_SEPARATOR + codePath;
        merged.putIfAbsent(new File(currentPath).getAbsolutePath(),
                SourceCodePath.builder().setPath(currentPath));
        return new ArrayList<>(merged.values());
    }

    /**
     * reference project to module
     *
     * @param project current maven project
     */
    private static void buildModules(MavenProject project, ProjectBuilder projectBuilder, MavenSession mavenSession, Map<String, String> moduleList,
                                     String codePath, Log log) {
        Map<String, MavenProject> referenceMavenProject = new HashMap<>(20);
        //if module's version is SNAPSHOT
        if (project.getProjectReferences().isEmpty()) {
            referenceMavenProject = collectProject(project, projectBuilder, mavenSession, log);
        }
        //if module's version isn't  SNAPSHOT
        else {
            addByProjectReference(referenceMavenProject, project.getProjectReferences());
        }
        for (Map.Entry<String, MavenProject> mavenProject : referenceMavenProject.entrySet()) {
            if (log.isDebugEnabled()) {
                log.debug(project.getName() + " references mavenProject is: " + mavenProject.getValue().getName());
            }
            String artifactId = mavenProject.getValue().getModel().getArtifactId();
            String groupId = mavenProject.getValue().getGroupId();
            moduleList.put(groupId + ":" + artifactId, mavenProject.getValue().getBasedir() + FILE_SEPARATOR + codePath);
        }
    }

    /**
     * addByProjectReference
     *
     * @param referenceMavenProject target reference map
     * @param sourceProject         source reference map
     */
    public static void addByProjectReference(Map<String, MavenProject> referenceMavenProject, Map<String, MavenProject> sourceProject) {
        if (sourceProject.isEmpty()) {
            return;
        }
        referenceMavenProject.putAll(sourceProject);
        for (Map.Entry<String, MavenProject> map : sourceProject.entrySet()) {
            addByProjectReference(referenceMavenProject, map.getValue().getProjectReferences());
        }
    }

    /**
     * load MavenProject from pom.xml
     *
     * @param project        current project
     * @param projectBuilder projectBuilder
     * @param session        maven session
     * @param log            log
     * @return Map
     */
    public static Map<String, MavenProject> collectProject(MavenProject project, ProjectBuilder projectBuilder, MavenSession session, Log log) {
        Map<String, MavenProject> mavenProjects = new HashMap<>(40);
        List<String> pomPath = new ArrayList<>();
        getPomFilePath(getRootPath(project, log), pomPath);
        for (String s : pomPath) {
            File pomFile = new File(s);
            ProjectBuildingRequest request = new DefaultProjectBuildingRequest(session.getProjectBuildingRequest());
            try {
                MavenProject target = projectBuilder.build(pomFile, request).getProject();
                mavenProjects.put(target.getGroupId() + ":" + target.getArtifactId(), target);
            } catch (ProjectBuildingException e) {
                log.info(e.getMessage());
            }
        }
        return mavenProjects;
    }

    /**
     * @param file rootProject path
     * @param path all pom.xml path
     */
    private static void getPomFilePath(File file, List<String> path) {
        File[] fs = file.listFiles();
        assert fs != null;
        for (File f : fs) {
            if (!f.isDirectory()) {
                if (f.getPath().endsWith("pom.xml")) {
                    path.add(f.getPath());
                }
            } else {
                getPomFilePath(f, path);
            }
        }
    }


    /**
     * RootParentPath
     *
     * @param project current Project
     */
    private static File getRootPath(MavenProject project, Log log) {
        if (project.hasParent()) {
            MavenProject mavenProject = project.getParent();
            if (log.isDebugEnabled()) {
                log.debug(project.getName() + " parent is: " + mavenProject.getName());
            }
            if (null != mavenProject) {
                if (mavenProject.getBasedir() == null) {
                    return project.getBasedir();
                } else {
                    return getRootPath(mavenProject, log);
                }
            } else {
                return project.getBasedir();
            }
        } else {
            return project.getBasedir();
        }
    }
}