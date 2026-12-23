package com.twiggy.genie.address.mapper;

import com.twiggy.genie.address.dto.response.AddressResponse;
import com.twiggy.genie.entity.DeliveryAddress;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeMap;
import org.springframework.stereotype.Component;

/**
 * Maps delivery-address entities to API records through the shared
 * {@link ModelMapper}. The explicit record converter is the allow-list of
 * exposed fields.
 */
@Component
public class DeliveryAddressMapper {

    private final ModelMapper modelMapper;

    public DeliveryAddressMapper(ModelMapper modelMapper) {
        this.modelMapper = modelMapper;
        TypeMap<DeliveryAddress, AddressResponse> typeMap =
                modelMapper.getTypeMap(DeliveryAddress.class, AddressResponse.class);
        if (typeMap == null) {
            typeMap = modelMapper.createTypeMap(DeliveryAddress.class, AddressResponse.class);
        }
        typeMap.setConverter(context -> toResponseValue(context.getSource()));
    }

    public AddressResponse toResponse(DeliveryAddress address) {
        return modelMapper.map(address, AddressResponse.class);
    }

    private static AddressResponse toResponseValue(DeliveryAddress address) {
        return new AddressResponse(
                address.getId(),
                address.getLabel(),
                address.getLine1(),
                address.getLine2(),
                address.getCity(),
                address.getState(),
                address.getPostalCode(),
                address.getLat(),
                address.getLng(),
                address.getContactPhone(),
                address.isDefault());
    }
}
