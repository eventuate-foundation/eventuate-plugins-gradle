package io.eventuate.plugins.gradle.testvariants

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.process.ExecOutput

/**
 * The running containers of a dockerCompose configuration, as a map from compose service to its container's image and configuration:
 * the image's registry digests, and the config hash that Docker Compose labelled the container with when it created it.
 * The configurations share a Compose project and service names, so another configuration's containers can answer for this one's services;
 * the config hash then differs, so a variant task is not reused for tests that ran against another stack.
 * Looked up once per build, when the first variant task that uses the configuration runs, after the script has started the containers.
 */
class ComposeContainers {

    final String configurationName
    final List<File> composeFiles
    // The services that ComposeUp starts, or all the compose files' services when empty
    final List<String> startedServices
    final Map<String, String> environment

    private final Project project
    private final String projectName
    private Map<String, Map<String, String>> containers

    ComposeContainers(Project project, String configurationName, List<File> composeFiles, List<String> startedServices,
                      Map<String, String> environment, String projectName) {
        this.project = project
        this.configurationName = configurationName
        this.composeFiles = composeFiles
        this.startedServices = startedServices
        this.environment = environment
        this.projectName = projectName
    }

    synchronized Map<String, Map<String, String>> get() {
        if (containers == null)
            containers = lookUp()
        containers
    }

    private Map<String, Map<String, String>> lookUp() {
        def containerIds = execute(composeCommand(['ps', '-q'] + startedServices)).readLines().findAll()
        if (!containerIds)
            throw new GradleException("No containers of the dockerCompose configuration '$configurationName' are running: start them with ./gradlew ${configurationName}ComposeUp")

        Map<String, List<String>> serviceContainers = execute(['docker', 'inspect', '--format',
                                                               '{{index .Config.Labels "com.docker.compose.service"}} {{.Image}} {{index .Config.Labels "com.docker.compose.config-hash"}}'] + containerIds)
                .readLines().findAll().collectEntries { line ->
                    def (service, image, configHash) = line.split(' ', 3).toList()
                    [(service): [image, configHash]]
                }

        checkStartedServicesAreRunning(serviceContainers.keySet())

        // An image that was built locally and never pushed has no repo digest, so its image ID identifies it
        Map<String, String> digests = execute(['docker', 'image', 'inspect', '--format', '{{.Id}} {{range $i, $d := .RepoDigests}}{{if $i}},{{end}}{{$d}}{{end}}'] + serviceContainers.values()*.get(0).toSet().toList())
                .readLines().findAll().collectEntries { line ->
                    def parts = line.split(' ', 2)
                    [(parts[0]): parts.length > 1 && parts[1] ? parts[1] : parts[0]]
                }

        new TreeMap<String, Map<String, String>>(serviceContainers.collectEntries { service, container ->
            [(service): [image: digests[container[0]], configHash: container[1]]]
        })
    }

    private void checkStartedServicesAreRunning(Set<String> runningServices) {
        def expectedServices = startedServices ?: execute(composeCommand(['config', '--services'])).readLines().findAll()
        def notRunning = expectedServices.toSet() - runningServices
        if (notRunning)
            throw new GradleException("Services ${notRunning.sort()} of the dockerCompose configuration '$configurationName' are not running: start them with ./gradlew ${configurationName}ComposeUp")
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

    private ExecOutput exec(List<String> command) {
        // Inside the closure, whose delegate is the ExecSpec, environment would be the spec's own environment
        Map<String, String> composeEnvironment = environment
        project.providers.exec { spec ->
            spec.commandLine(command)
            spec.environment(composeEnvironment)
        }
    }
}
