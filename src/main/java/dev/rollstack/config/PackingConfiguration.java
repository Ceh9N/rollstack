package dev.rollstack.config;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.OrderGenerator;
import dev.rollstack.packing.Packer;
import dev.rollstack.packing.SyntheticCatalogue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PackingConfiguration {

    @Bean
    ContainerSpec containerSpec(ContainerProperties properties) {
        return properties.toSpec();
    }

    @Bean
    Packer packer(ContainerSpec spec) {
        return new Packer(spec);
    }

    @Bean
    OrderGenerator orderGenerator(Packer packer) {
        return new OrderGenerator(SyntheticCatalogue.PRODUCTS, packer);
    }
}
