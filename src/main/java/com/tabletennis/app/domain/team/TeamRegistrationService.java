package com.tabletennis.app.domain.team;
import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.Side;
import com.tabletennis.app.domain.match.dto.MatchRequest;
import com.tabletennis.app.domain.tournament.TournamentService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class TeamRegistrationService {
    private final TournamentTeamRegistrationRepository repository;
    private final TeamRosterRepository rosters;
    private final TeamMemberRepository members;
    private final TeamService teams;
    private final TournamentService tournaments;
    private final EntityManager em;
    private TeamResponses.Registration response(TournamentTeamRegistration r) {
        return new TeamResponses.Registration(r.getRegistrationId(),r.getTournamentYear(),r.getTournamentId(),r.getTeamId(),
            r.getStatus(),r.getAppliedAt(),r.getReviewedAt(),r.getNotes(),rosters.findByRegistrationIdOrderByRosterId(r.getRegistrationId()));
    }
    public List<TeamResponses.Registration> list(int year,int id) {
        tournaments.require(year,id);
        return repository.findByTournamentYearAndTournamentIdOrderByRegistrationId(year,id).stream().map(this::response).toList();
    }
    private void validatePlayers(int year,int id,List<Integer> ids,int excluded) {
        if(rosters.countActivePlayers(year,id,ids,excluded)>0)
            throw new ApiException(ErrorCode.CONFLICT,"같은 대회에 다른 팀으로 접수한 선수가 있습니다.");
    }
    @Transactional public TeamResponses.Registration apply(int year,int id,TeamRequests.Apply request,Jwt jwt) {
        var tournament=tournaments.lock(year,id);
        var team=teams.lock(request.teamId()); teams.authorize(team,jwt,false);
        tournaments.validateRegistration(tournament,repository.countByTournamentYearAndTournamentIdAndStatusNot(year,id,RegistrationStatus.REJECTED));
        if(repository.existsByTournamentYearAndTournamentIdAndTeamId(year,id,team.getTeamId()))
            throw new ApiException(ErrorCode.CONFLICT,"이미 접수한 팀입니다. 재접수하려면 기존 접수를 취소하세요.");
        var ids=request.rosterUserIds();
        if(new HashSet<>(ids).size()!=ids.size() || !ids.contains(team.getCaptainId()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR,"로스터는 중복 없이 팀장을 포함해야 합니다.");
        for(int uid:ids) if(!members.existsById(new TeamMemberId(team.getTeamId(),uid)))
            throw new ApiException(ErrorCode.CONFLICT,"팀원만 로스터에 포함할 수 있습니다.");
        validatePlayers(year,id,ids,-1);
        var r=new TournamentTeamRegistration(); r.setTournamentYear(year); r.setTournamentId(id); r.setTeamId(team.getTeamId());
        r.setStatus(RegistrationStatus.PENDING); r.setAppliedAt(TeamService.today()); r.setNotes(request.notes()); repository.saveAndFlush(r);
        for(int uid:ids) {
            TeamRoster roster=new TeamRoster(); roster.setRegistrationId(r.getRegistrationId()); roster.setUserId(uid);
            roster.setIsCaptain(uid==team.getCaptainId()?"Y":"N"); rosters.save(roster);
        }
        return response(r);
    }
    private TournamentTeamRegistration require(int year,int id,int registrationId) {
        var r=repository.findById(registrationId).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND));
        if(r.getTournamentYear()!=year || r.getTournamentId()!=id) throw new ApiException(ErrorCode.NOT_FOUND);
        return r;
    }
    @Transactional public TeamResponses.Registration review(int year,int id,int registrationId,TeamRequests.Review request) {
        var tournament=tournaments.lock(year,id); var r=require(year,id,registrationId);
        if(request.status()==RegistrationStatus.PENDING) throw new ApiException(ErrorCode.VALIDATION_ERROR,"승인 또는 거절만 가능합니다.");
        if(r.getStatus()!=request.status()) {
            if(r.getStatus()==RegistrationStatus.APPROVED) ensureUnassigned(r);
            if(r.getStatus()==RegistrationStatus.REJECTED && request.status()==RegistrationStatus.APPROVED) {
                tournaments.validateRegistration(tournament,repository.countByTournamentYearAndTournamentIdAndStatusNot(year,id,RegistrationStatus.REJECTED));
                validatePlayers(year,id,rosters.findByRegistrationIdOrderByRosterId(registrationId).stream().map(TeamRoster::getUserId).toList(),registrationId);
            }
        }
        r.setStatus(request.status()); r.setReviewedAt(TeamService.today()); r.setNotes(request.notes()); return response(r);
    }
    @Transactional public void cancel(int year,int id,int registrationId,Jwt jwt) {
        tournaments.lock(year,id); var r=require(year,id,registrationId);
        teams.authorize(teams.require(r.getTeamId()),jwt,true);
        if(r.getStatus()==RegistrationStatus.APPROVED && !"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ApiException(ErrorCode.FORBIDDEN,"승인된 접수는 관리자만 취소할 수 있습니다.");
        ensureUnassigned(r); repository.delete(r);
    }
    private void ensureUnassigned(TournamentTeamRegistration r) {
        if(r.getStatus()!=RegistrationStatus.APPROVED) return;
        long count=((Number)em.createNativeQuery("""
            select count(*) from team_roster tr where tr.registration_id=:rid and (
              exists (select 1 from match_participant mp join "match" m on m.match_id=mp.match_id
                join competition c on c.competition_id=m.competition_id
                where c.match_format='TEAM' and c.tournament_year=:year and c.tournament_id=:tid and mp.user_id=tr.user_id)
              or exists (select 1 from group_participant gp join "group" g on g.group_id=gp.group_id
                join competition c on c.competition_id=g.competition_id
                where c.match_format='TEAM' and c.tournament_year=:year and c.tournament_id=:tid and gp.user_id=tr.user_id))
            """).setParameter("rid",r.getRegistrationId()).setParameter("year",r.getTournamentYear())
            .setParameter("tid",r.getTournamentId()).getSingleResult()).longValue();
        if(count>0) throw new ApiException(ErrorCode.CONFLICT,"조 또는 경기에 배정된 로스터는 취소하거나 거절할 수 없습니다.");
    }
    public boolean approved(int year,int id,int userId) { return !rosters.approvedRegistrations(year,id,userId).isEmpty(); }
    public void validateMatch(int year,int id,MatchRequest request) {
        tournaments.lock(year,id);
        Map<Side,Integer> sides=new EnumMap<>(Side.class);
        for(var p:request.participants()) {
            var ids=rosters.approvedRegistrations(year,id,p.userId());
            if(ids.size()!=1) throw new ApiException(ErrorCode.CONFLICT,"승인된 팀 로스터의 선수만 배정할 수 있습니다.");
            Integer previous=sides.putIfAbsent(p.side(),ids.get(0));
            if(previous!=null && !previous.equals(ids.get(0))) throw new ApiException(ErrorCode.CONFLICT,"한 진영은 같은 팀의 선수로 구성해야 합니다.");
        }
        if(sides.size()==2 && Objects.equals(sides.get(Side.SIDE_A),sides.get(Side.SIDE_B)))
            throw new ApiException(ErrorCode.CONFLICT,"같은 팀끼리 대결할 수 없습니다.");
    }
}
