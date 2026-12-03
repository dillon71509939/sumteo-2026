package kr.ac.kopo.sumteo.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserProfileRequestDto(
        @NotBlank @Size(max = 50) String displayName,
        @Size(max = 20) String phone,
        @NotNull @Size(max = 50) String previousDisplayName,
        @Size(max = 20) String previousPhone
) {}
