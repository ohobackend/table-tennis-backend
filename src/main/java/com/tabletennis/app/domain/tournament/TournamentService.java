package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.*;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.domain.tournament.dto.*;
import com.tabletennis.app.domain.tournament.mapper.TournamentMapper;
import com.tabletennis.app.domain.user.UserService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TournamentService {
    private final TournamentRepository repository;
    private final TournamentRuleRepository ruleRepository;
    private final TournamentMapper mapper;
    private final UserService users;
    private final EntityManager em;

    public Tournament require(int year, int id) {
        return repository.findById(new TournamentId(year, id))
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private static double roundOneDecimal(long completed, long total) {
        return total <= 0 ? 0.0 : Math.round((completed * 1000.0) / total) / 10.0;
    }

    public TournamentResponse toResponse(Tournament t) {
        int year = t.getId().getTournamentYear();
        int tid = t.getId().getTournamentId();
        long legacyParticipants = ((Number) em.createNativeQuery(
            "select count(*) from tournament_participant where tournament_year=:y and tournament_id=:id and status='ACTIVE'")
            .setParameter("y", year).setParameter("id", tid).getSingleResult()).longValue();
        long entryParticipants = ((Number) em.createNativeQuery("""
            select count(ce.entry_id)
            from competition_entry ce
            join competition c on c.competition_id = ce.competition_id
            where c.tournament_year=:y and c.tournament_id=:id
              and ce.team_generation_type = 'MANUAL'
            """).setParameter("y", year).setParameter("id", tid).getSingleResult()).longValue();
        long currentParticipants = legacyParticipants > 0 ? legacyParticipants : entryParticipants;
        int competitionCount = ((Number) em.createNativeQuery(
            "select count(*) from competition where tournament_year=:y and tournament_id=:id")
            .setParameter("y", year).setParameter("id", tid).getSingleResult()).intValue();
        Object[] matchStats = (Object[]) em.createNativeQuery("""
            select count(m.match_id),
                   coalesce(sum(case when m.status in ('COMPLETED','WALKOVER') then 1 else 0 end), 0)
            from "match" m
            join competition c on c.competition_id = m.competition_id
            where c.tournament_year=:y and c.tournament_id=:id
            """).setParameter("y", year).setParameter("id", tid).getSingleResult();
        long totalMatches = ((Number) matchStats[0]).longValue();
        long completedMatches = ((Number) matchStats[1]).longValue();
        double progressRate = roundOneDecimal(completedMatches, totalMatches);
        return mapper.response(t, currentParticipants, competitionCount, totalMatches, completedMatches, progressRate);
    }

    public TournamentSummaryResponse summary(int year, int id) {
        Tournament t = require(year, id);
        long memberCount = ((Number) em.createNativeQuery("select count(*) from member").getSingleResult()).longValue();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
            select c.competition_id,
                   c.competition_name,
                   coalesce(c.event_type, c.match_format, 'SINGLES') as event_type,
                   c.status,
                   (select count(*) from competition_entry ce where ce.competition_id = c.competition_id and ce.team_generation_type = 'MANUAL') as entry_cnt,
                   (select count(*) from "match" m where m.competition_id = c.competition_id) as total_matches,
                   (select count(*) from "match" m where m.competition_id = c.competition_id and m.status in ('COMPLETED','WALKOVER')) as completed_matches,
                   (select count(*) from "group" g where g.competition_id = c.competition_id) as group_cnt
            from competition c
            where c.tournament_year = :y and c.tournament_id = :id
            order by coalesce(c.competition_order, 999999), c.competition_id
            """).setParameter("y", year).setParameter("id", id).getResultList();

        long totalEntries = 0;
        long totalMatches = 0;
        long completedMatches = 0;
        int drawsGenerated = 0;
        List<TournamentSummaryResponse.CompetitionSummaryItem> compItems = new java.util.ArrayList<>(rows.size());
        for (Object[] row : rows) {
            int cid = ((Number) row[0]).intValue();
            String cname = (String) row[1];
            String eventType = (String) row[2];
            Status compStatus = row[3] != null ? Status.valueOf((String) row[3]) : Status.SCHEDULED;
            long entryCnt = ((Number) row[4]).longValue();
            long compTotalMatches = ((Number) row[5]).longValue();
            long compCompletedMatches = ((Number) row[6]).longValue();
            long groupCnt = ((Number) row[7]).longValue();

            totalEntries += entryCnt;
            totalMatches += compTotalMatches;
            completedMatches += compCompletedMatches;
            if (compTotalMatches > 0 || groupCnt > 0) {
                drawsGenerated++;
            }
            compItems.add(new TournamentSummaryResponse.CompetitionSummaryItem(
                cid,
                cname,
                eventType,
                entryCnt,
                compTotalMatches,
                compCompletedMatches,
                roundOneDecimal(compCompletedMatches, compTotalMatches),
                compStatus
            ));
        }

        return new TournamentSummaryResponse(
            year,
            id,
            t.getTournamentName(),
            t.getStartDate(),
            t.getRegion(),
            t.getHostName(),
            t.getLocation(),
            memberCount,
            totalEntries,
            rows.size(),
            totalMatches,
            completedMatches,
            roundOneDecimal(completedMatches, totalMatches),
            compItems,
            new TournamentSummaryResponse.PipelineSummary(
                memberCount,
                totalEntries,
                drawsGenerated,
                completedMatches
            )
        );
    }

    public TournamentResponse get(int year, int id) {
        return toResponse(require(year, id));
    }

    public ApiResponse<List<TournamentResponse>> list(int page, int size, String sort, String keyword,
                                                      Status status, LocalDate fromDate, LocalDate toDate) {
        Specification<Tournament> spec = Queries.search(keyword, "tournamentName", "location", "region", "hostName");
        if (status != null) {
            spec = spec.and(Queries.eq("status", status));
        }
        if (fromDate != null) {
            spec = spec.and((root, q, b) -> b.greaterThanOrEqualTo(root.get("endDate"), fromDate));
        }
        if (toDate != null) {
            spec = spec.and((root, q, b) -> b.lessThanOrEqualTo(root.get("startDate"), toDate));
        }
        var p = repository.findAll(spec,
            Queries.page(page, size, sort, "startDate", Set.of("startDate", "endDate", "tournamentName")));
        return ApiResponse.page(p.map(this::toResponse).getContent(), page, size, p.getTotalElements());
    }

    private void validate(TournamentRequest r) {
        if (r.registrationStart() != null && r.registrationEnd() != null && r.registrationEnd().isBefore(r.registrationStart()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "접수 종료일은 접수 시작일 이후여야 합니다.");
        if (r.endDate().isBefore(r.startDate()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "종료일은 시작일 이후여야 합니다.");
        if (r.organizerId() != null) users.require(r.organizerId());
        if (r.status() != null && r.status() != Status.SCHEDULED && r.status() != Status.IN_PROGRESS
            && r.status() != Status.COMPLETED && r.status() != Status.CANCELLED) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "유효하지 않은 대회 상태입니다.");
        }
    }

    @Transactional
    public TournamentResponse create(TournamentRequest r) {
        validate(r);
        Tournament t = new Tournament();
        t.setId(new TournamentId(r.tournamentYear(),
            ((Number) em.createNativeQuery("select nextval('tournament_id_seq')").getSingleResult()).intValue()));
        mapper.update(r, t);
        t.setStatus(r.status() != null ? r.status() : Status.SCHEDULED);
        return toResponse(repository.saveAndFlush(t));
    }

    @Transactional
    public TournamentResponse update(int year, int id, TournamentRequest r) {
        if (r.tournamentYear() != year)
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "대회 연도는 변경할 수 없습니다.");
        validate(r);
        Tournament t = lock(year, id);
        mapper.update(r, t);
        if (r.status() != null) {
            t.setStatus(r.status());
        }
        return toResponse(repository.saveAndFlush(t));
    }

    @Transactional
    public TournamentResponse copy(int year, int id) {
        Tournament src = require(year, id);
        int newId = ((Number) em.createNativeQuery("select nextval('tournament_id_seq')").getSingleResult()).intValue();
        Tournament copy = new Tournament();
        copy.setId(new TournamentId(year, newId));
        String suffix = " (복사)";
        String baseName = src.getTournamentName();
        String newName = baseName.length() + suffix.length() <= 100
            ? baseName + suffix
            : baseName.substring(0, 100 - suffix.length()) + suffix;
        copy.setTournamentName(newName);
        copy.setRegion(src.getRegion());
        copy.setHostName(src.getHostName());
        copy.setLocation(src.getLocation());
        copy.setOrganizerId(src.getOrganizerId());
        copy.setStartDate(src.getStartDate());
        copy.setEndDate(src.getEndDate());
        copy.setEntryFee(src.getEntryFee());
        copy.setEventInfo(src.getEventInfo());
        copy.setPrizeInfo(src.getPrizeInfo());
        copy.setNotes(src.getNotes());
        copy.setCapacity(src.getCapacity());
        copy.setRegistrationStart(src.getRegistrationStart());
        copy.setRegistrationEnd(src.getRegistrationEnd());
        copy.setIsClosed("N");
        copy.setIsFinalized("N");
        copy.setFinalizedAt(null);
        copy.setCourtCount(src.getCourtCount());
        copy.setAllowPublicResults(src.getAllowPublicResults());
        copy.setDefaultCompetitionType(src.getDefaultCompetitionType());
        copy.setStatus(Status.SCHEDULED);
        repository.saveAndFlush(copy);

        ruleRepository.findById(new TournamentId(year, id)).ifPresent(srcRule -> {
            TournamentRule ruleCopy = new TournamentRule();
            ruleCopy.setId(new TournamentId(year, newId));
            ruleCopy.setBestOf(srcRule.getBestOf());
            ruleCopy.setTargetScore(srcRule.getTargetScore());
            ruleCopy.setDeuceEnabled(srcRule.getDeuceEnabled());
            ruleCopy.setTimeoutCount(srcRule.getTimeoutCount());
            ruleCopy.setWinPoints(srcRule.getWinPoints());
            ruleCopy.setLossPoints(srcRule.getLossPoints());
            ruleCopy.setWalkoverLossPoints(srcRule.getWalkoverLossPoints());
            ruleCopy.setForfeitLossPoints(srcRule.getForfeitLossPoints());
            ruleCopy.setTieBreakOrder(srcRule.getTieBreakOrder());
            ruleCopy.setIncludeWalkoverInStats(srcRule.getIncludeWalkoverInStats());
            ruleRepository.saveAndFlush(ruleCopy);
        });

        return toResponse(copy);
    }

    @Transactional
    public void delete(int year, int id) {
        Tournament t = lock(year, id);
        long inProgressStages = ((Number) em.createNativeQuery(
            "select count(*) from competition where tournament_year=:y and tournament_id=:id and status='IN_PROGRESS'")
            .setParameter("y", year).setParameter("id", id).getSingleResult()).longValue();
        if (t.getStatus() == Status.IN_PROGRESS || inProgressStages > 0) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "진행 중인 대회는 삭제할 수 없습니다.");
        }
        repository.delete(t);
    }

    public Tournament lock(int year, int id) {
        em.flush();
        Tournament t = em.find(Tournament.class, new TournamentId(year, id), LockModeType.PESSIMISTIC_WRITE);
        if (t == null) throw new ApiException(ErrorCode.NOT_FOUND);
        em.refresh(t);
        if ("Y".equals(t.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT, "Tournament is finalized.");
        return t;
    }

    public void validateRegistration(Tournament t, long count) {
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        if ("Y".equals(t.getIsClosed()) || (t.getRegistrationStart() != null && today.isBefore(t.getRegistrationStart()))
            || (t.getRegistrationEnd() != null && today.isAfter(t.getRegistrationEnd())))
            throw new ApiException(ErrorCode.CONFLICT, "접수 기간이 아니거나 마감된 대회입니다.");
        if (t.getCapacity() != null && count >= t.getCapacity())
            throw new ApiException(ErrorCode.CONFLICT, "대회 정원을 초과했습니다.");
    }
}
