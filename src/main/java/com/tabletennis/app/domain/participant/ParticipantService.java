package com.tabletennis.app.domain.participant;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.*;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.domain.participant.dto.*;
import com.tabletennis.app.domain.tournament.TournamentService;
import com.tabletennis.app.domain.user.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ParticipantService {
    private final TournamentParticipantRepository repository;
    private final TournamentService tournaments;
    private final UserService users;
    private final UserRepository userRepository;
    private final EntityManager em;

    public boolean registered(int year, int tournamentId, int userId) {
        return repository.count(Queries.<TournamentParticipant>eq("tournamentYear", year)
            .and(Queries.eq("tournamentId", tournamentId))
            .and(Queries.eq("userId", userId))
            .and(Queries.eq("status", "ACTIVE"))) > 0;
    }

    private boolean existsAnyStatus(int year, int tournamentId, int userId) {
        return repository.count(Queries.<TournamentParticipant>eq("tournamentYear", year)
            .and(Queries.eq("tournamentId", tournamentId))
            .and(Queries.eq("userId", userId))) > 0;
    }

    private long activeCount(int year, int tournamentId) {
        return repository.count(Queries.<TournamentParticipant>eq("tournamentYear", year)
            .and(Queries.eq("tournamentId", tournamentId))
            .and(Queries.eq("status", "ACTIVE")));
    }

    private ParticipantResponse response(TournamentParticipant p) {
        return new ParticipantResponse(
            p.getParticipantId(), p.getTournamentYear(), p.getTournamentId(),
            users.get(p.getUserId()), p.getRegiDate(), p.getFinalRank(), p.getNotes(), p.getUpDate(),
            p.getDivision(), p.getIsSeed(), p.getSeedNumber(), p.getStatus()
        );
    }

    public ApiResponse<List<ParticipantResponse>> list(int year, int id, int page, int size, String sort, String keyword) {
        tournaments.require(year, id);
        Specification<TournamentParticipant> spec = Queries.<TournamentParticipant>eq("tournamentYear", year)
            .and(Queries.eq("tournamentId", id));
        if (keyword != null && !keyword.isBlank()) {
            spec = spec.and((root, query, b) -> {
                var sub = query.subquery(Integer.class);
                var user = sub.from(User.class);
                sub.select(user.get("userId"))
                    .where(Queries.<User>search(keyword, "userName", "realName", "clubName").toPredicate(user, query, b));
                return root.get("userId").in(sub);
            });
        }
        var p = repository.findAll(spec, Queries.page(page, size, sort, "regiDate", Set.of("participantId", "regiDate", "finalRank", "seedNumber")));
        return ApiResponse.page(p.map(this::response).getContent(), page, size, p.getTotalElements());
    }

    @Transactional
    public ParticipantResponse create(int year, int id, ParticipantRequest r) {
        var tournament = tournaments.lock(year, id);
        users.require(r.userId());
        tournaments.validateRegistration(tournament, activeCount(year, id));
        if (existsAnyStatus(year, id, r.userId())) throw new ApiException(ErrorCode.CONFLICT);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        TournamentParticipant p = new TournamentParticipant();
        p.setTournamentYear(year);
        p.setTournamentId(id);
        p.setUserId(r.userId());
        p.setRegiDate(today);
        p.setUpDate(today);
        p.setFinalRank(r.finalRank());
        p.setNotes(r.notes());
        p.setDivision(r.division());
        p.setIsSeed(Boolean.TRUE.equals(r.isSeed()));
        p.setSeedNumber(r.seedNumber());
        p.setStatus(r.status() != null ? r.status() : "ACTIVE");
        return response(repository.saveAndFlush(p));
    }

    @Transactional
    public BulkParticipantRequest.BulkParticipantResponse bulkCreate(int year, int id, BulkParticipantRequest request) {
        var tournament = tournaments.lock(year, id);
        long currentCount = activeCount(year, id);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

        Set<Integer> existingUserIds = new HashSet<>();
        for (var ep : repository.findAll(Queries.<TournamentParticipant>eq("tournamentYear", year).and(Queries.eq("tournamentId", id)))) {
            existingUserIds.add(ep.getUserId());
        }

        List<ParticipantResponse> created = new ArrayList<>();
        List<BulkParticipantRequest.Failure> failures = new ArrayList<>();

        for (int i = 0; i < request.participants().size(); i++) {
            int rowNumber = i + 1;
            var item = request.participants().get(i);
            if (item == null || item.userId() == null || item.userId() <= 0) {
                failures.add(new BulkParticipantRequest.Failure(rowNumber, "유효한 회원 ID(userId)가 필요합니다."));
                continue;
            }
            if (!userRepository.existsById(item.userId())) {
                failures.add(new BulkParticipantRequest.Failure(rowNumber, "존재하지 않는 회원입니다: userId=" + item.userId()));
                continue;
            }
            if (!existingUserIds.add(item.userId())) {
                failures.add(new BulkParticipantRequest.Failure(rowNumber, "이미 등록되었거나 중복된 회원입니다: userId=" + item.userId()));
                continue;
            }
            String status = item.status() != null ? item.status() : "ACTIVE";
            if (!Set.of("ACTIVE", "CANCELLED").contains(status)) {
                failures.add(new BulkParticipantRequest.Failure(rowNumber, "유효하지 않은 상태값입니다: " + status));
                existingUserIds.remove(item.userId());
                continue;
            }
            if ("ACTIVE".equals(status)) {
                try {
                    tournaments.validateRegistration(tournament, currentCount);
                } catch (ApiException e) {
                    failures.add(new BulkParticipantRequest.Failure(rowNumber, e.getMessage()));
                    existingUserIds.remove(item.userId());
                    continue;
                }
            }
            TournamentParticipant p = new TournamentParticipant();
            p.setTournamentYear(year);
            p.setTournamentId(id);
            p.setUserId(item.userId());
            p.setRegiDate(today);
            p.setUpDate(today);
            p.setFinalRank(item.finalRank());
            p.setNotes(item.notes());
            p.setDivision(item.division());
            p.setIsSeed(Boolean.TRUE.equals(item.isSeed()));
            p.setSeedNumber(item.seedNumber());
            p.setStatus(status);
            created.add(response(repository.saveAndFlush(p)));
            if ("ACTIVE".equals(status)) currentCount++;
        }

        return new BulkParticipantRequest.BulkParticipantResponse(
            request.participants().size(),
            created.size(),
            failures.size(),
            created,
            failures
        );
    }

    private TournamentParticipant require(int year, int id, int participantId) {
        tournaments.require(year, id);
        TournamentParticipant p = repository.findById(participantId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (p.getTournamentYear() != year || p.getTournamentId() != id) throw new ApiException(ErrorCode.NOT_FOUND);
        return p;
    }

    @Transactional
    public ParticipantResponse update(int year, int id, int participantId, ParticipantRequest r) {
        tournaments.lock(year, id);
        TournamentParticipant p = require(year, id, participantId);
        if (!p.getUserId().equals(r.userId()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "참가 선수는 변경할 수 없습니다.");
        p.setFinalRank(r.finalRank());
        p.setNotes(r.notes());
        if (r.division() != null) p.setDivision(r.division());
        if (r.isSeed() != null) p.setIsSeed(r.isSeed());
        if (r.seedNumber() != null) p.setSeedNumber(r.seedNumber());
        if (r.status() != null) p.setStatus(r.status());
        p.setUpDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        return response(p);
    }

    @Transactional
    public void delete(int year, int id, int participantId) {
        tournaments.lock(year, id);
        TournamentParticipant p = require(year, id, participantId);
        long tournamentMatches = ((Number) em.createNativeQuery("""
            select count(*) from "match" m
            join competition c on c.competition_id = m.competition_id
            where c.tournament_year=:year and c.tournament_id=:tid
            """).setParameter("year", year).setParameter("tid", id).getSingleResult()).longValue();
        if (tournamentMatches > 0) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "이미 생성된 경기가 있는 대회에서는 참가자를 삭제할 수 없습니다. 참가취소(status=CANCELLED)를 사용하세요.");
        }
        long assigned = ((Number) em.createNativeQuery("""
            select count(*) from group_participant gp join "group" g on g.group_id=gp.group_id
            join competition c on c.competition_id=g.competition_id
            where c.tournament_year=:year and c.tournament_id=:tid and gp.user_id=:uid
            """).setParameter("year", year).setParameter("tid", id).setParameter("uid", p.getUserId()).getSingleResult()).longValue();
        if (assigned > 0) throw new ApiException(ErrorCode.CONFLICT, "조에 배정된 참가자는 삭제할 수 없습니다.");
        repository.delete(p);
    }
}
