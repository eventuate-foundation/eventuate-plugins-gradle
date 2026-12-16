package io.eventuate.plugins.gradle.testvariants

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.process.ExecOutput

/**
 * The images of the running containers of a dockerCompose configuration, as a map from compose service to the image's registry digests.
 * Looked up once per build, when the first variant task that uses the configuration runs, after the script has started the containers.
 */
class ComposeContainerImages {

    final String configurationName
    final List<File> composeFiles
    // The services that ComposeUp starts, or all the compose files' services when empty
    final List<String> startedServices
    final Map<String, String> environment

    private final Project project
    private final String projectName
    private Map<String, String> images

    ComposeContainerImages(Project project, String configurationName, List<File> composeFiles, List<String> startedServices,
                           Map<String, String> environment, String projectName) {
        this.project = project
        this.configurationName = configurationName
        this.composeFiles = composeFiles
        this.startedServices = startedServices
        this.environment = environment
        this.projectName = projectName
    }

    synchronized Map<String, String> get() {
        if (images == null)
            images = lookUp()
        images
    }

    private Map<String, String> lookUp() {
        def containerIds = execute(composeCommand(['ps', '-q'] + startedServices)).readLines().findAll()
        if (!containerIds)
            throw new GradleException("No containers of the dockerCompose configuration '$configurationName' are running: start them with ./gradlew ${configurationName}ComposeUp")

        Map<String, String> serviceImages = execute(['docker', 'inspect', '--format', '{{index .Config.Labels "com.docker.compose.service"}} {{.Image}}'] + containerIds)
                .readLines().findAll().collectEntries { line ->
                    def (service, image) = line.split(' ', 2).toList()
                    [(service): image]
                }

        checkRunningContainersAreTheStack(serviceImages.keySet())

        // An image that was built locally and never pushed has no repo digest, so its image ID identifies it
        Map<String, String> digests = execute(['docker', 'image', 'inspect', '--format', '{{.Id}} {{range $i, $d := .RepoDigests}}{{if $i}},{{end}}{{$d}}{{end}}'] + serviceImages.values().toSet().toList())
                .readLines().findAll().collectEntries { line ->
                    def parts = line.split(' ', 2)
                    [(parts[0]): parts.length > 1 && parts[1] ? parts[1] : parts[0]]
                }

        new TreeMap<String, String>(serviceImages.collectEntries { service, image -> [(service): digests[image]] })
    }

    // The configurations share a Compose project and service names, so another configuration's containers can answer for this one's services.
    // A running container is this configuration's when Docker Compose would keep it, rather than recreate it, for these compose files,
    // even if another configuration with an identical service definition created it. A dry run of up decides, because for a service
    // with a build section, docker compose config --hash differs from the hash that up records on the container.
    private void checkRunningContainersAreTheStack(Set<String> runningServices) {
        def expectedServices = startedServices ?: execute(composeCommand(['config', '--services'])).readLines().findAll()
        def notRunning = expectedServices.toSet() - runningServices
        if (notRunning)
            throw new GradleException("Services ${notRunning.sort()} of the dockerCompose configuration '$configurationName' are not running: start them with ./gradlew ${configurationName}ComposeUp")

        // The dry run reports each container on stderr, such as "DRY-RUN MODE -  Container eventuate-cdc-mysql-1  Recreate"
        def recreated = executeForStandardError(composeCommand(['--dry-run', 'up', '--detach', '--no-build', '--no-deps', '--pull', 'never'] + startedServices))
                .readLines().collect { (it =~ /Container (\S+)\s+Recreate$/) }.findAll { it.find() }.collect { it.group(1) }
        if (recreated)
            throw new GradleException("Containers ${recreated.sort()} are running, but with a different definition from the compose files of the dockerCompose configuration '$configurationName' (${composeFiles*.name.join(', ')}): run ./gradlew ${configurationName}ComposeUp")
    }

    private List<String> composeCommand(List<String> args) {
        def command = ['docker', 'compose', '--project-directory', project.rootDir.path]
        if (projectName)
            command += ['-p', projectName]
        composeFiles.each { command += ['-f', it.path] }
        command + args
    }

    private String execute(List<String> command) {
        exec(command).standardOutput.asText.get()
    }

    private String executeForStandardError(List<String> command) {
        exec(command).standardError.asText.get()
    }

    private ExecOutput exec(List<String> command) {
        // Inside the closure, whose delegate is the ExecSpec, environment would be the spec's own environment
        Map<String, String> composeEnvironment = environment
        project.providers.exec { spec ->
            spec.commandLine(command)
            spec.environment(composeEnvironment)
        }
    }
}
