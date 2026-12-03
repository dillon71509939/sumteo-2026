package kr.ac.kopo.sumteo.dto.elder;

import jakarta.validation.constraints.*;

public record UpdateElderConsentRequestDto(@NotNull Boolean consentSms) {}
