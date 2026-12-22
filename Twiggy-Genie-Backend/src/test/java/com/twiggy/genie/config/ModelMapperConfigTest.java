package com.twiggy.genie.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.modelmapper.convention.MatchingStrategies;

class ModelMapperConfigTest {

    @Test
    void configuresStrictMatchingAndNullSkipping() {
        ModelMapper mapper = new ModelMapperConfig().modelMapper();

        assertThat(mapper.getConfiguration().getMatchingStrategy())
                .isEqualTo(MatchingStrategies.STRICT);
        assertThat(mapper.getConfiguration().isSkipNullEnabled()).isTrue();
    }
}
