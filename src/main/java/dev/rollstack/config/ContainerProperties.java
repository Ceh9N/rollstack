package dev.rollstack.config;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.Dimensions;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Roll container limits. The defaults in application.properties are assumptions,
 * not measured values: replace them with the real container data.
 */
@ConfigurationProperties("rollstack.container")
public record ContainerProperties(
        int widthMm, int depthMm, int heightMm, int maxPayloadGrams, int minSupportPercent) {

    public ContainerSpec toSpec() {
        return new ContainerSpec(new Dimensions(widthMm, depthMm, heightMm), maxPayloadGrams, minSupportPercent);
    }
}
