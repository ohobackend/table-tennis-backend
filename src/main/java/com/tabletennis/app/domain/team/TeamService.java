package com.tabletennis.app.domain.team;
import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.*;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.domain.user.UserService;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.jwt.Jwt;
import java.time.*;
import java.util.Set;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class TeamService {
    private final TeamRepository repository;
    private final TeamMemberRepository members;
    private final TournamentTeamRegistrationRepository registrations;
    private final UserService users;
    private final EntityManager em;
    static LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Seoul")); }
    public Team require(int id) { return repository.findById(id).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND)); }
    public Team lock(int id) {
        Team t=em.find(Team.class,id,LockModeType.PESSIMISTIC_WRITE);
        if(t==null) throw new ApiException(ErrorCode.NOT_FOUND);
        return t;
    }
    public void authorize(Team t,Jwt jwt,boolean adminAllowed) {
        if(!jwt.getSubject().equals(t.getCaptainId().toString()) && !(adminAllowed && "ADMIN".equals(jwt.getClaimAsString("role"))))
            throw new ApiException(ErrorCode.FORBIDDEN);
    }
    private TeamResponses.Detail response(Team t) {
        return new TeamResponses.Detail(t.getTeamId(),t.getTeamName(),t.getTeamType(),t.getCaptainId(),
            t.getLogoImage(),t.getDescription(),t.getCreatedAt(),members.findByIdTeamIdOrderByIdUserId(t.getTeamId()));
    }
    public TeamResponses.Detail get(int id) { return response(require(id)); }
    public ApiResponse<?> list(int page,int size,String keyword,TeamType type) {
        var spec=Queries.<Team>search(keyword,"teamName");
        if(type!=null) spec=spec.and(Queries.eq("teamType",type));
        var p=repository.findAll(spec,Queries.page(page,size,"teamId,desc","teamId",Set.of("teamId")));
        return ApiResponse.page(p.map(this::response).getContent(),page,size,p.getTotalElements());
    }
    private void assign(Team t,TeamRequests.Save r) {
        t.setTeamName(r.teamName()); t.setTeamType(r.teamType()); t.setLogoImage(r.logoImage()); t.setDescription(r.description());
    }
    @Transactional public TeamResponses.Detail create(TeamRequests.Save r,Jwt jwt) {
        int uid=Integer.parseInt(jwt.getSubject()); users.require(uid);
        Team t=new Team(); assign(t,r); t.setCaptainId(uid); t.setCreatedAt(today()); repository.saveAndFlush(t);
        addMember(t.getTeamId(),uid,TeamRole.CAPTAIN); return response(t);
    }
    private TeamMember addMember(int id,int uid,TeamRole role) {
        TeamMember m=new TeamMember(); m.setId(new TeamMemberId(id,uid)); m.setRole(role); m.setJoinedAt(today());
        return members.saveAndFlush(m);
    }
    @Transactional public TeamResponses.Detail update(int id,TeamRequests.Save r,Jwt jwt) {
        Team t=lock(id); authorize(t,jwt,true); assign(t,r); return response(t);
    }
    @Transactional public void delete(int id,Jwt jwt) {
        Team t=lock(id); authorize(t,jwt,true);
        if(registrations.existsByTeamId(id)) throw new ApiException(ErrorCode.CONFLICT,"접수 이력이 있는 팀은 삭제할 수 없습니다.");
        repository.delete(t);
    }
    @Transactional public TeamMember add(int id,int uid,Jwt jwt) {
        Team t=lock(id); authorize(t,jwt,true); users.require(uid);
        if(members.existsById(new TeamMemberId(id,uid))) throw new ApiException(ErrorCode.CONFLICT,"이미 팀원입니다.");
        return addMember(id,uid,TeamRole.MEMBER);
    }
    @Transactional public void remove(int id,int uid,Jwt jwt) {
        Team t=lock(id); authorize(t,jwt,true);
        if(t.getCaptainId()==uid) throw new ApiException(ErrorCode.CONFLICT,"팀장을 먼저 위임해야 합니다.");
        members.delete(members.findById(new TeamMemberId(id,uid)).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND)));
    }
    @Transactional public TeamResponses.Detail captain(int id,int uid,Jwt jwt) {
        Team t=lock(id); authorize(t,jwt,true);
        TeamMember next=members.findById(new TeamMemberId(id,uid)).orElseThrow(()->new ApiException(ErrorCode.CONFLICT,"팀원에게만 위임할 수 있습니다."));
        if(t.getCaptainId()==uid) return response(t);
        TeamMember old=members.findById(new TeamMemberId(id,t.getCaptainId())).orElseThrow();
        old.setRole(TeamRole.MEMBER); members.flush();
        next.setRole(TeamRole.CAPTAIN); t.setCaptainId(uid); return response(t);
    }
}
