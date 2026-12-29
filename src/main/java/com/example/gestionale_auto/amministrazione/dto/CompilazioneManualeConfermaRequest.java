package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.constraints.NotNull;

public record CompilazioneManualeConfermaRequest(@NotNull Long versioneAttesa) {}
