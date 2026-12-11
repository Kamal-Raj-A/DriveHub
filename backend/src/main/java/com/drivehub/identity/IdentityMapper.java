package com.drivehub.identity;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
interface IdentityMapper {
    IdentityDtos.Profile profile(CurrentUser principal);
}
