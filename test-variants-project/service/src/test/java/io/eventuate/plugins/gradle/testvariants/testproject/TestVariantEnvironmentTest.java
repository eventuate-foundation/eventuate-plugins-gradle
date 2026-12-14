package io.eventuate.plugins.gradle.testvariants.testproject;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class TestVariantEnvironmentTest {

  @Test
  void shouldGetTheVariantsEnvironment() {
    String expected = System.getProperty("expectedTestVariantValue");
    assertNotNull(expected);
    assertEquals(expected, System.getenv("TEST_VARIANT_VALUE"));
  }

  @Test
  void shouldInheritTheParentsAttributes() {
    assertEquals("plain", System.getProperty("expectedFlavor"));
  }
}
