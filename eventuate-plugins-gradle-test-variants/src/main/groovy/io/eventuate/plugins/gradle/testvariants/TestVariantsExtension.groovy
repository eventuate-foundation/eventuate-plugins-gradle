package io.eventuate.plugins.gradle.testvariants

import org.gradle.api.GradleException
import org.gradle.api.Project

/**
 * The root project's {@code testVariants} block: the repository's variants.
 */
class TestVariantsExtension {

    final Map<String, TestVariant> variants = new LinkedHashMap<>()

    private final Set<String> attributeNames = []

    // The root project, whose dockerCompose configurations the variants' composeStack blocks create
    Project root

    void variant(String name, Closure configuration) {
        declare(name, null, configuration)
    }

    // Not private: a closure can't call a private method of a class that Gradle subclasses, as it does for extensions
    protected void declare(String name, TestVariant parent, Closure configuration) {
        if (variants.containsKey(name))
            throw new GradleException("Test variant '$name' is declared more than once")
        def variant = new TestVariant(name, attributeNames)
        if (parent != null)
            variant.inheritFrom(parent)
        configuration.delegate = variant
        configuration.resolveStrategy = Closure.DELEGATE_FIRST
        configuration.call()
        variants[name] = variant
        if (variant.declaresCompose)
            createComposeConfiguration(variant)
        variant.nestedVariants.each { suffix, nestedConfiguration ->
            declare(name + suffix.capitalize(), variant, nestedConfiguration)
        }
    }

    protected void createComposeConfiguration(TestVariant variant) {
        if (root.tasks.findByName("${variant.name}ComposeUp"))
            throw new GradleException("Test variant '${variant.name}' declares a composeStack block, so the dockerCompose configuration '${variant.name}' can't be declared too")
        def settings = root.extensions.getByName('dockerCompose').createNested(variant.name)
        settings.projectName = null
        settings.useComposeFiles = variant.compose.files
        settings.startedServices = variant.compose.services
        variant.compose.environment.each { variable, value -> settings.environment.put(variable, value) }
        if (variant.compose.noDeps)
            settings.upAdditionalArgs = ['--no-deps']
    }
}
