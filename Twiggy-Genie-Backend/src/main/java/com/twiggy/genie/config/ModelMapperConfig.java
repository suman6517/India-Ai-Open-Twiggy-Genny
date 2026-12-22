package com.twiggy.genie.config;

import org.modelmapper.ModelMapper;
import org.modelmapper.convention.MatchingStrategies;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Single shared ModelMapper configuration for non-auth feature mappers.
 *
 * <p>Strict matching prevents accidental field-name matches, and null skipping
 * avoids overwriting existing values during update-style mappings. Java record
 * destinations are configured explicitly by the feature mapper because
 * ModelMapper cannot instantiate records directly.
 */
@Configuration
public class ModelMapperConfig {

    @Bean
    public ModelMapper modelMapper() {
        ModelMapper mapper = new ModelMapper();
        mapper.getConfiguration()
                .setMatchingStrategy(MatchingStrategies.STRICT)
                .setSkipNullEnabled(true);
        return mapper;
    }
}
