package io.eventuate.plugins.gradle.testvariants

/**
 * A test variant: its attributes, which subprojects select tests by, and the environment variables that the test JVM reads.
 * Any method called with one argument in the declaration, such as {@code database 'mysql'}, declares an attribute.
 */
class TestVariant {

    final String name
    final Map<String, Object> attributes = [:]
    final Map<String, String> environment = [:]
    boolean optIn
    TestVariant parent
    // The variant's own or inherited compose stack, or null
    ComposeStack compose
    // Whether the variant declares a composeStack block, and so gets its own dockerCompose configuration
    boolean declaresCompose

    // Suffix and configuration of each nested variant, declared once this variant is fully configured
    final Map<String, Closure> nestedVariants = new LinkedHashMap<>()

    private final Set<String> attributeNames

    TestVariant(String name, Set<String> attributeNames) {
        this.name = name
        this.attributeNames = attributeNames
    }

    /**
     * A nested variant, named this variant's name followed by the suffix, inherits this variant's attributes, environment and optIn flag.
     */
    void variant(String suffix, Closure configuration) {
        nestedVariants[suffix] = configuration
    }

    void inheritFrom(TestVariant parent) {
        this.parent = parent
        attributes.putAll(parent.attributes)
        environment.putAll(parent.environment)
        optIn = parent.optIn
        compose = parent.compose?.copy()
    }

    /**
     * Declares the variant's compose stack, from which the plugin creates the dockerCompose configuration named after the variant.
     * It is not called compose, because inside a variant closure that name resolves to Groovy's Closure.compose(Closure).
     */
    void composeStack(Closure configuration) {
        if (compose == null)
            compose = new ComposeStack()
        declaresCompose = true
        configuration.delegate = compose
        configuration.resolveStrategy = Closure.DELEGATE_FIRST
        configuration.call()
    }

    void optIn(boolean optIn) {
        this.optIn = optIn
    }

    void environment(Map<String, ?> variables) {
        variables.each { variable, value -> environment[variable] = value.toString() }
    }

    def methodMissing(String attribute, def args) {
        Object[] values = args as Object[]
        if (values.length != 1)
            throw new MissingMethodException(attribute, TestVariant, values)
        attributes[attribute] = values[0]
        attributeNames << attribute
        null
    }

    // An attribute that no variant declares is an error, so that a misspelt attribute doesn't silently select nothing
    def propertyMissing(String attribute) {
        if (!attributeNames.contains(attribute))
            throw new MissingPropertyException("No test variant declares the attribute '$attribute'", attribute, TestVariant)
        attributes[attribute]
    }

    @Override
    String toString() {
        name
    }
}
