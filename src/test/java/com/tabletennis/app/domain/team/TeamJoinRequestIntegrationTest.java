package com.tabletennis.app.domain.team;

import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.domain.user.User;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TeamJoinRequestIntegrationTest extends ApiIntegrationTest {
    protected String team(User captain) throws Exception {
        var result=mvc.perform(body(post("/api/v1/teams").with(member(captain.getUserId())),
            Map.of("teamName",captain.getUserName(),"teamType","CLUB"))).andExpect(status().isCreated()).andReturn();
        return "/api/v1/teams/"+json.readTree(result.getResponse().getContentAsString()).path("data").path("teamId").asInt();
    }
    protected String apply(String team,User user) throws Exception {
        var result=mvc.perform(body(post(team+"/join-requests").with(member(user.getUserId())),Map.of("message","Hello")))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("PENDING"))
            .andExpect(jsonPath("$.data.userId").value(user.getUserId()))
            .andExpect(jsonPath("$.data.requestedAt").exists()).andReturn();
        return team+"/join-requests/"+json.readTree(result.getResponse().getContentAsString()).path("data").path("requestId").asInt();
    }
    @Test void approvalAddsMemberAndPreventsDuplicateOrRepeatedReview() throws Exception {
        var captain=user("JoinCaptain"); var applicant=user("JoinApplicant"); var t=team(captain);
        var r=apply(t,applicant);
        mvc.perform(body(post(t+"/join-requests").with(member(applicant.getUserId())),Map.of())).andExpect(status().isConflict());
        mvc.perform(body(post(t+"/join-requests").with(member(captain.getUserId())),Map.of())).andExpect(status().isConflict());
        mvc.perform(body(put(r).with(member(captain.getUserId())),Map.of("status","APPROVED")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.reviewedAt").exists());
        mvc.perform(get(t)).andExpect(jsonPath("$.data.members.length()").value(2))
            .andExpect(jsonPath("$.data.members[?(@.id.userId == "+applicant.getUserId()+")].role").value("MEMBER"));
        mvc.perform(body(post(t+"/join-requests").with(member(applicant.getUserId())),Map.of())).andExpect(status().isConflict());
        mvc.perform(body(put(r).with(admin()),Map.of("status","REJECTED"))).andExpect(status().isConflict());
        mvc.perform(delete(r).with(member(applicant.getUserId()))).andExpect(status().isConflict());
    }
    @Test void rejectionAndCancellationAllowReapplicationAndStatusFiltering() throws Exception {
        var captain=user("RejectCaptain"); var applicant=user("RejectApplicant"); var t=team(captain);
        var r=apply(t,applicant);
        mvc.perform(body(put(r).with(admin()),Map.of("status","REJECTED"))).andExpect(status().isOk());
        mvc.perform(get(t)).andExpect(jsonPath("$.data.members.length()").value(1));
        var next=apply(t,applicant);
        mvc.perform(get(t+"/join-requests?status=PENDING").with(member(captain.getUserId())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        mvc.perform(get(t+"/join-requests?status=REJECTED").with(admin()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("REJECTED"));
        mvc.perform(get(t+"/join-requests").with(admin())).andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(delete(next).with(member(applicant.getUserId()))).andExpect(status().isOk());
        mvc.perform(delete(next).with(member(applicant.getUserId()))).andExpect(status().isNotFound());
        apply(t,applicant);
    }
    @Test void enforcesAuthenticationOwnershipAndTeamScope() throws Exception {
        var captain=user("AuthCaptain"); var applicant=user("AuthApplicant"); var other=user("OtherCaptain");
        var t=team(captain); var otherTeam=team(other); var r=apply(t,applicant);
        mvc.perform(get(t+"/join-requests")).andExpect(status().isUnauthorized());
        mvc.perform(body(post(t+"/join-requests"),Map.of())).andExpect(status().isUnauthorized());
        mvc.perform(body(put(r),Map.of("status","APPROVED"))).andExpect(status().isUnauthorized());
        mvc.perform(delete(r)).andExpect(status().isUnauthorized());
        for(var u:java.util.List.of(applicant,other)) {
            mvc.perform(get(t+"/join-requests").with(member(u.getUserId()))).andExpect(status().isForbidden());
            mvc.perform(body(put(r).with(member(u.getUserId())),Map.of("status","APPROVED"))).andExpect(status().isForbidden());
        }
        mvc.perform(delete(r).with(member(captain.getUserId()))).andExpect(status().isForbidden());
        mvc.perform(delete(r).with(admin())).andExpect(status().isForbidden());
        String wrong=r.replace(t+"/",otherTeam+"/");
        mvc.perform(body(put(wrong).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isNotFound());
        mvc.perform(delete(wrong).with(member(applicant.getUserId()))).andExpect(status().isNotFound());
        mvc.perform(body(put(r).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isOk());
    }
    @Test void validatesInputsMissingResourcesAndMembershipAddedBeforeReview() throws Exception {
        var captain=user("ValidCaptain"); var applicant=user("ValidApplicant"); var t=team(captain); var r=apply(t,applicant);
        for(var value:java.util.List.of("PENDING","INVALID"))
            mvc.perform(body(put(r).with(admin()),Map.of("status",value))).andExpect(status().isBadRequest());
        mvc.perform(body(put(r).with(admin()),Map.of())).andExpect(status().isBadRequest());
        mvc.perform(get(t+"/join-requests?status=INVALID").with(admin())).andExpect(status().isBadRequest());
        mvc.perform(body(post(t+"/join-requests").with(member(applicant.getUserId())),Map.of("message","x".repeat(201)))).andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/teams/2147483647/join-requests").with(member(applicant.getUserId())),Map.of())).andExpect(status().isNotFound());
        mvc.perform(body(put(t+"/join-requests/2147483647").with(admin()),Map.of("status","APPROVED"))).andExpect(status().isNotFound());
        mvc.perform(body(post(t+"/members").with(admin()),Map.of("userId",applicant.getUserId()))).andExpect(status().isCreated());
        mvc.perform(body(put(r).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isConflict());
        mvc.perform(get(t+"/join-requests?status=PENDING").with(admin())).andExpect(jsonPath("$.data.length()").value(1));
    }
}
