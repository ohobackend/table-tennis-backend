package com.tabletennis.app.domain.group;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.*;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.domain.audit.AuditLogService;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.group.dto.GroupRequests.*;
import com.tabletennis.app.domain.participant.ParticipantService;
import com.tabletennis.app.domain.user.UserService;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupService {
    private final com.tabletennis.app.domain.team.TeamRegistrationService teamRegistrations;
    private final com.tabletennis.app.domain.tournament.TournamentService tournaments;
    private final GroupRepository repository;
    private final GroupParticipantRepository participants;
    private final CompetitionService competitions;
    private final ParticipantService registrations;
    private final UserService users;
    private final EntityManager em;
    private final CompetitionGuard guard;
    private final AuditLogService auditLogs;

    private Competition lockCompetition(int id) {
        Competition c = guard.lock(id);
        if (c == null) throw new ApiException(ErrorCode.NOT_FOUND);
        return c;
    }

    public Group require(int id) {
        return repository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    public ApiResponse<?> list(int competitionId, int page, int size, String sort) {
        competitions.require(competitionId);
        var p = repository.findAll(Queries.eq("competitionId", competitionId),
            Queries.page(page, size, sort, "creatDate", Set.of("groupId", "groupName", "creatDate")));
        return ApiResponse.page(p.getContent(), page, size, p.getTotalElements());
    }

    @Transactional
    public Group create(int competitionId, Create r) {
        Competition c = lockCompetition(competitionId);
        if (!"Y".equals(c.getHasGroups())) throw new ApiException(ErrorCode.CONFLICT, "조 편성을 사용하지 않는 경기 단계입니다.");
        Group g = new Group();
        g.setCompetitionId(competitionId);
        g.setGroupName(r.groupName());
        g.setCreatDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        g.setUpDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        return repository.saveAndFlush(g);
    }

    @Transactional
    public Group update(int id, Create r) {
        Group g = guard.group(id);
        g.setGroupName(r.groupName());
        g.setUpDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        return g;
    }

    public ApiResponse<?> participants(int id, int page, int size, String sort) {
        require(id);
        var p = participants.findAll((root, q, b) -> b.equal(root.get("id").get("groupId"), id),
            Queries.page(page, size, sort, "creatDate", Set.of("creatDate", "groupRank")));
        return ApiResponse.page(p.map(g -> Map.of("groupId", g.getId().getGroupId(), "userId", g.getId().getUserId(),
            "user", users.get(g.getId().getUserId()), "details", g)).getContent(), page, size, p.getTotalElements());
    }

    @Transactional
    public GroupParticipant add(int id, Participant r) {
        Group g = guard.group(id);
        Competition c = em.find(Competition.class, g.getCompetitionId(), LockModeType.PESSIMISTIC_WRITE);
        tournaments.lock(c.getTournamentYear(), c.getTournamentId());
        users.require(r.userId());
        boolean registered;
        if (c.getMatchFormat() == com.tabletennis.app.common.util.MatchFormat.TEAM) {
            registered = teamRegistrations.approved(c.getTournamentYear(), c.getTournamentId(), r.userId());
        } else registered = registrations.registered(c.getTournamentYear(), c.getTournamentId(), r.userId());
        if (!registered) throw new ApiException(ErrorCode.CONFLICT, "대회 참가 등록이 필요합니다.");
        long already = ((Number) em.createNativeQuery("""
            select count(*) from group_participant gp join "group" g on gp.group_id=g.group_id
            where g.competition_id=:cid and gp.user_id=:uid
            """).setParameter("cid", c.getCompetitionId()).setParameter("uid", r.userId()).getSingleResult()).longValue();
        if (already > 0) throw new ApiException(ErrorCode.CONFLICT, "이미 이 경기 단계의 조에 등록된 선수입니다.");
        long count = participants.count((root, q, b) -> b.equal(root.get("id").get("groupId"), id));
        if (c.getPlayersPerGroup() != null && count >= c.getPlayersPerGroup())
            throw new ApiException(ErrorCode.CONFLICT, "조 정원을 초과했습니다.");
        GroupParticipant p = new GroupParticipant();
        p.setId(new GroupParticipantId(id, r.userId()));
        p.setGroupRank(r.groupRank());
        p.setCreatDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        p.setUpDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        return participants.saveAndFlush(p);
    }

    @Transactional
    public GroupParticipant moveParticipant(int competitionId, MoveParticipant r) {
        if (r.fromGroupId().equals(r.toGroupId())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "출발 조와 도착 조가 같습니다.");
        }
        Competition c = lockCompetition(competitionId);
        Group fromGroup = guard.group(r.fromGroupId());
        Group toGroup = guard.group(r.toGroupId());
        if (!fromGroup.getCompetitionId().equals(competitionId) || !toGroup.getCompetitionId().equals(competitionId)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "해당 경기 단계에 속하지 않는 조입니다.");
        }
        GroupParticipant existing = participants.findById(new GroupParticipantId(r.fromGroupId(), r.userId()))
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "출발 조에 해당 선수가 존재하지 않습니다."));
        if (participants.existsById(new GroupParticipantId(r.toGroupId(), r.userId()))) {
            throw new ApiException(ErrorCode.CONFLICT, "도착 조에 이미 존재하는 선수입니다.");
        }
        long existingMatches = ((Number) em.createNativeQuery("""
            select count(*) from match_participant mp
            join "match" m on m.match_id = mp.match_id
            where m.group_id = :gid and mp.user_id = :uid
            """).setParameter("gid", r.fromGroupId()).setParameter("uid", r.userId()).getSingleResult()).longValue();
        if (existingMatches > 0) {
            throw new ApiException(ErrorCode.CONFLICT, "이미 경기가 배정된 선수는 조를 이동할 수 없습니다.");
        }
        long targetCount = participants.count((root, q, b) -> b.equal(root.get("id").get("groupId"), r.toGroupId()));
        if (c.getPlayersPerGroup() != null && targetCount >= c.getPlayersPerGroup()) {
            throw new ApiException(ErrorCode.CONFLICT, "도착 조의 정원을 초과했습니다.");
        }

        participants.delete(existing);
        participants.flush();

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        GroupParticipant moved = new GroupParticipant();
        moved.setId(new GroupParticipantId(r.toGroupId(), r.userId()));
        moved.setCreatDate(today);
        moved.setUpDate(today);
        participants.saveAndFlush(moved);

        auditLogs.record(
            c.getTournamentYear(), c.getTournamentId(),
            "GROUP_MOVE_PARTICIPANT",
            "user:" + r.userId(),
            "group:" + fromGroup.getGroupId() + "(" + fromGroup.getGroupName() + ")",
            "group:" + toGroup.getGroupId() + "(" + toGroup.getGroupName() + ")",
            r.reason()
        );
        return moved;
    }

    @Transactional
    public GroupParticipant rank(int id, int userId, Rank r) {
        guard.group(id);
        var p = participants.findById(new GroupParticipantId(id, userId))
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        p.setGroupRank(r.groupRank());
        p.setUpDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        return p;
    }

    @Transactional
    public void delete(int id) {
        Group g = guard.group(id);
        lockCompetition(g.getCompetitionId());
        long matches = ((Number) em.createNativeQuery("select count(*) from \"match\" where group_id=:id")
            .setParameter("id", id).getSingleResult()).longValue();
        if (matches > 0) throw new ApiException(ErrorCode.CONFLICT, "경기가 연결된 조는 삭제할 수 없습니다.");
        repository.delete(g);
    }
}
