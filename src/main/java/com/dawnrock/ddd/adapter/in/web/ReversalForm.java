package com.dawnrock.ddd.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Getter;
import lombok.Setter;

import com.dawnrock.ddd.application.PostManualEntryCommand;

/** Formulario de anular un asiento manual (#260, R44): solo el motivo; el asiento va en la ruta. */
@Getter
@Setter
public class ReversalForm {

    @NotBlank(message = "{validation.journal-entry.reason}")
    @Size(max = PostManualEntryCommand.MAX_REASON_LENGTH, message = "{validation.journal-entry.reason}")
    private String reason;
}
