// The archetype plugin does not preserve file permissions, so make the Maven wrapper executable again.
def projectDir = new File(request.outputDirectory, request.artifactId)
new File(projectDir, "mvnw").setExecutable(true, false)
