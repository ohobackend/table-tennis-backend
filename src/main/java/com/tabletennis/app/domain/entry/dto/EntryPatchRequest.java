package com.tabletennis.app.domain.entry.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class EntryPatchRequest {
    private Boolean attended;

    @Pattern(regexp = "CONFIRMED|WARNING", message = "eligibilityStatus는 CONFIRMED 또는 WARNING이어야 합니다.")
    private String eligibilityStatus;

    @Size(max = 300)
    private String eligibilityMessage;
    private boolean eligibilityMessagePresent;

    @Positive(message = "시드 번호는 1 이상이어야 합니다.")
    private Integer seedNumber;
    private boolean seedNumberPresent;

    @Size(max = 200)
    private String notes;
    private boolean notesPresent;

    public void setAttended(Boolean attended) {
        this.attended = attended;
    }

    public void setEligibilityStatus(String eligibilityStatus) {
        this.eligibilityStatus = eligibilityStatus;
    }

    @JsonSetter("eligibilityMessage")
    public void setEligibilityMessage(String eligibilityMessage) {
        this.eligibilityMessage = eligibilityMessage;
        this.eligibilityMessagePresent = true;
    }

    @JsonSetter("seedNumber")
    public void setSeedNumber(Integer seedNumber) {
        this.seedNumber = seedNumber;
        this.seedNumberPresent = true;
    }

    @JsonSetter("notes")
    public void setNotes(String notes) {
        this.notes = notes;
        this.notesPresent = true;
    }
}
