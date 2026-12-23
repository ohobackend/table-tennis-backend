package com.tabletennis.app.domain.competition;
import com.tabletennis.app.domain.competition.dto.*;
import com.tabletennis.app.domain.competition.mapper.*;
import com.tabletennis.app.domain.criteria.EventCriteria;
import com.tabletennis.app.domain.criteria.EventCriteriaService;
import com.tabletennis.app.domain.tournament.Tournament;
import com.tabletennis.app.domain.tournament.TournamentService;
import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.*;
import com.tabletennis.app.common.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class CompetitionService {
    private final CompetitionGuard guard;
    private final jakarta.persistence.EntityManager em;
    private final CompetitionRepository repository;
    private final TournamentService tournaments;
    private final CompetitionMapper mapper;
    private final EventCriteriaService eventCriteria;
    private final com.tabletennis.app.domain.match.MatchRepository matches;
    private final com.tabletennis.app.domain.group.GroupRepository groups;

    public Competition require(int id) { return repository.findById(id).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND)); }

    public ApiResponse<List<Competition>> list(int year,int id,int page,int size,String sort) {
        tournaments.require(year,id);
        var p=repository.findAll(Queries.<Competition>eq("tournamentYear",year).and(Queries.eq("tournamentId",id)),
            Queries.page(page,size,sort,"competitionOrder",Set.of("competitionId","competitionOrder","competitionName")));
        return ApiResponse.page(p.getContent(),page,size,p.getTotalElements());
    }

    private CompetitionRequest resolveAndValidate(int year, int tournamentId, Tournament tournament, CompetitionRequest r) {
        EventCriteria criteria = r.criteriaId() != null ? eventCriteria.require(r.criteriaId()) : null;
        String name = (r.competitionName() != null && !r.competitionName().isBlank())
            ? r.competitionName().trim()
            : (criteria != null ? criteria.getName() : null);
        if (name == null || name.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "종목명(competitionName) 또는 종목 기준(criteriaId)은 필수입니다.");
        }

        String eventType = r.eventType();
        if ((eventType == null || eventType.isBlank()) && criteria != null) {
            eventType = criteria.getCategory();
        }

        MatchFormat matchFormat = r.matchFormat();
        if (matchFormat == null && criteria != null) {
            matchFormat = switch (criteria.getCategory()) {
                case "SINGLES" -> MatchFormat.SINGLES;
                case "TEAM" -> MatchFormat.TEAM;
                default -> MatchFormat.DOUBLES;
            };
        }
        if (matchFormat == null && eventType != null) {
            matchFormat = "SINGLES".equals(eventType) ? MatchFormat.SINGLES
                : ("TEAM".equals(eventType) ? MatchFormat.TEAM : MatchFormat.DOUBLES);
        }
        if (matchFormat == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "경기 방식(matchFormat)은 필수입니다.");
        }
        if (eventType == null || eventType.isBlank()) {
            eventType = matchFormat.name();
        }

        CompetitionType compType = r.competitionType();
        if (compType == null) {
            if (criteria != null) {
                String defType = tournament != null && tournament.getDefaultCompetitionType() != null
                    ? tournament.getDefaultCompetitionType() : "GROUP_STAGE";
                compType = CompetitionType.valueOf(defType);
            } else {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "대회 진행 유형(competitionType)은 필수입니다.");
            }
        }

        String hasGroups = r.hasGroups();
        if (hasGroups == null) {
            if (criteria != null) {
                hasGroups = compType == CompetitionType.GROUP_STAGE ? "Y" : "N";
            } else {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "조 편성 여부(hasGroups)는 필수입니다.");
            }
        }

        Integer playersPerGroup = r.playersPerGroup();
        if ("Y".equals(hasGroups) && playersPerGroup == null) {
            if (criteria != null) {
                playersPerGroup = 4;
            } else {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "조별 인원수가 필요합니다.");
            }
        }

        Integer order = r.competitionOrder();
        if (order == null) {
            if (criteria != null) {
                int maxOrder = ((Number) em.createNativeQuery(
                    "select coalesce(max(competition_order), 0) from competition where tournament_year=:y and tournament_id=:id")
                    .setParameter("y", year).setParameter("id", tournamentId).getSingleResult()).intValue();
                order = maxOrder + 1;
            } else {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "경기 순서(competitionOrder)는 필수입니다.");
            }
        }

        String description = (r.description() != null && !r.description().isBlank())
            ? r.description()
            : (criteria != null ? criteria.getDescription() : r.description());

        Status status = r.status();
        if (status == null) {
            if (criteria != null) {
                status = Status.SCHEDULED;
            } else {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "상태(status)는 필수입니다.");
            }
        }
        if (status == Status.WALKOVER) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "WALKOVER is a match-only status.");
        }

        return new CompetitionRequest(
            r.criteriaId(), name, eventType, compType, matchFormat,
            order, hasGroups, playersPerGroup, description, status
        );
    }

    private void checkDuplicateName(int year, int tournamentId, String name, Integer excludeCompetitionId) {
        long dupCount;
        if (excludeCompetitionId == null) {
            dupCount = ((Number) em.createNativeQuery("""
                select count(*) from competition
                where tournament_year = :y and tournament_id = :tid
                  and lower(competition_name) = lower(:name)
                """)
                .setParameter("y", year)
                .setParameter("tid", tournamentId)
                .setParameter("name", name.trim())
                .getSingleResult()).longValue();
        } else {
            dupCount = ((Number) em.createNativeQuery("""
                select count(*) from competition
                where tournament_year = :y and tournament_id = :tid
                  and lower(competition_name) = lower(:name)
                  and competition_id <> :excludeId
                """)
                .setParameter("y", year)
                .setParameter("tid", tournamentId)
                .setParameter("name", name.trim())
                .setParameter("excludeId", excludeCompetitionId)
                .getSingleResult()).longValue();
        }
        if (dupCount > 0) {
            throw new ApiException(ErrorCode.CONFLICT, "같은 대회 내에 동일한 종목명이 이미 존재합니다: " + name);
        }
    }

    @Transactional
    public Competition create(int year,int id,CompetitionRequest r) {
        Tournament t = tournaments.lock(year,id);
        CompetitionRequest resolved = resolveAndValidate(year, id, t, r);
        checkDuplicateName(year, id, resolved.competitionName(), null);
        Competition c = new Competition();
        c.setTournamentYear(year);
        c.setTournamentId(id);
        mapper.update(resolved, c);
        c.setCriteriaId(resolved.criteriaId());
        c.setEventType(resolved.eventType());
        return repository.saveAndFlush(c);
    }

    @Transactional
    public Competition update(int id,CompetitionRequest r) {
        Competition c = guard.lock(id);
        if(c==null) throw new ApiException(ErrorCode.NOT_FOUND);
        Tournament t = tournaments.require(c.getTournamentYear(), c.getTournamentId());
        CompetitionRequest resolved = resolveAndValidate(c.getTournamentYear(), c.getTournamentId(), t, r);
        checkDuplicateName(c.getTournamentYear(), c.getTournamentId(), resolved.competitionName(), id);
        if((matches.count(Queries.eq("competitionId",id))>0 || groups.count(Queries.eq("competitionId",id))>0)
            && (c.getMatchFormat()!=resolved.matchFormat() || !Objects.equals(c.getHasGroups(),resolved.hasGroups()) || !Objects.equals(c.getPlayersPerGroup(),resolved.playersPerGroup()) || c.getCompetitionType()!=resolved.competitionType()))
            throw new ApiException(ErrorCode.CONFLICT,"조나 경기가 있는 단계의 경기 방식을 변경할 수 없습니다.");
        mapper.update(resolved, c);
        c.setCriteriaId(resolved.criteriaId());
        c.setEventType(resolved.eventType());
        return repository.saveAndFlush(c);
    }

    @Transactional public void delete(int id) { repository.delete(guard.lock(id)); }
}
