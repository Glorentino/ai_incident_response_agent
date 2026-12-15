package com.incidentresponse.api.incidents.dto;

import com.incidentresponse.api.incidents.Severity;
import com.incidentresponse.api.shared.Status;

import jakarta.validation.constraints.Pattern;

/**
 * Partial update (PATCH): every field is optional, and a null field means "leave unchanged".
 */
public class UpdateIncidentRequest {

    // @NotBlank would make the field required; @Pattern ignores null but rejects "" and "   ".
    @Pattern(regexp = ".*\\S.*", message = "must not be blank")
    private String service;

    private Severity severity;
    private Status status;

    public String getService() { return service; }
    public Severity getSeverity() { return severity; }
    public Status getStatus() { return status; }
}
