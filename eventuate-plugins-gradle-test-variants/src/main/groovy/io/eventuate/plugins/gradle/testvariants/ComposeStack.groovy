package io.eventuate.plugins.gradle.testvariants

/**
 * A variant's Docker Compose stack, declared in its {@code composeStack} block, from which the plugin creates the root dockerCompose configuration named after the variant.
 * A nested variant's stack starts from its parent's, and adds to it.
 */
class ComposeStack {

    final List<String> files = []
    // The services that ComposeUp starts, or all the compose files' services when empty
    final List<String> services = []
    // The variables that the compose files read, which, unlike the variant's environment, the test JVM doesn't get
    final Map<String, String> environment = [:]
    // Starts only the services, not the services they depend on
    boolean noDeps

    void files(String... files) {
        this.files.addAll(files)
    }

    void services(String... services) {
        this.services.addAll(services)
    }

    void environment(Map<String, ?> variables) {
        variables.each { variable, value -> environment[variable] = value.toString() }
    }

    void noDeps(boolean noDeps) {
        this.noDeps = noDeps
    }

    ComposeStack copy() {
        def copy = new ComposeStack()
        copy.files.addAll(files)
        copy.services.addAll(services)
        copy.environment.putAll(environment)
        copy.noDeps = noDeps
        copy
    }
}
