package com.tabletennis.app.domain.team;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.domain.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class TeamJoinRequestService {
    private final TeamService teams;
    private final UserService users;
    private final TeamMemberRepository members;
    private final TeamJoinRequestRepository requests;

    @Transactional public TeamJoinRequest create(int teamId,String message,Jwt jwt) {
        teams.lock(teamId);
        int userId=Integer.parseInt(jwt.getSubject());
        users.require(userId);
        if(members.existsById(new TeamMemberId(teamId,userId)))
            throw new ApiException(ErrorCode.CONFLICT,"Already a team member.");
        if(requests.existsByTeamIdAndUserIdAndStatus(teamId,userId,RegistrationStatus.PENDING))
            throw new ApiException(ErrorCode.CONFLICT,"A pending join request already exists.");
        TeamJoinRequest request=new TeamJoinRequest();
        request.setTeamId(teamId); request.setUserId(userId); request.setMessage(message);
        request.setStatus(RegistrationStatus.PENDING); request.setRequestedAt(TeamService.today());
        return requests.saveAndFlush(request);
    }
    public List<TeamJoinRequest> list(int teamId,RegistrationStatus status,Jwt jwt) {
        teams.authorize(teams.require(teamId),jwt,true);
        return status==null ? requests.findByTeamIdOrderByRequestIdDesc(teamId)
            : requests.findByTeamIdAndStatusOrderByRequestIdDesc(teamId,status);
    }
    private TeamJoinRequest require(int teamId,int requestId) {
        return requests.findByRequestIdAndTeamId(requestId,teamId)
            .orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND));
    }
    private void pending(TeamJoinRequest request) {
        if(request.getStatus()!=RegistrationStatus.PENDING)
            throw new ApiException(ErrorCode.CONFLICT,"Only pending requests can be reviewed or cancelled.");
    }
    @Transactional public TeamJoinRequest review(int teamId,int requestId,RegistrationStatus status,Jwt jwt) {
        teams.authorize(teams.lock(teamId),jwt,true);
        if(status==null || status==RegistrationStatus.PENDING) throw new ApiException(ErrorCode.VALIDATION_ERROR);
        TeamJoinRequest request=require(teamId,requestId); pending(request);
        if(status==RegistrationStatus.APPROVED) teams.add(teamId,request.getUserId(),jwt);
        request.setStatus(status); request.setReviewedAt(TeamService.today());
        return request;
    }
    @Transactional public void cancel(int teamId,int requestId,Jwt jwt) {
        teams.lock(teamId);
        TeamJoinRequest request=require(teamId,requestId);
        if(!request.getUserId().toString().equals(jwt.getSubject())) throw new ApiException(ErrorCode.FORBIDDEN);
        pending(request); requests.delete(request);
    }
}
