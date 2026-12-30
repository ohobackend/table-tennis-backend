package com.tabletennis.app.domain.backup;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.award.CompetitionAward;
import com.tabletennis.app.domain.award.CompetitionAwardRepository;
import com.tabletennis.app.domain.backup.dto.TournamentBackupPayload;
import com.tabletennis.app.domain.backup.dto.TournamentBackupPayload.*;
import com.tabletennis.app.domain.backup.dto.TournamentRestoreResponse;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.criteria.EventCriteriaRepository;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryMember;
import com.tabletennis.app.domain.entry.CompetitionEntryMemberRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.member.Member;
import com.tabletennis.app.domain.member.MemberRepository;
import com.tabletennis.app.domain.setscore.SetScore;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.tournament.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TournamentBackupService {
    public static final String SCHEMA_VERSION = "agot-1.0";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final TournamentRepository tournamentRepository;
    private final TournamentRuleRepository ruleRepository;
    private final CompetitionRepository competitionRepository;
    private final EventCriteriaRepository criteriaRepository;
    private final GroupRepository groupRepository;
    private final CompetitionEntryRepository entryRepository;
    private final CompetitionEntryMemberRepository entryMemberRepository;
    private final MemberRepository memberRepository;
    private final MatchRepository matchRepository;
    private final SetScoreRepository setScoreRepository;
    private final CompetitionAwardRepository awardRepository;
    private final EntityManager em;

    public TournamentBackupPayload backup(int year, int id) {
        Tournament t = tournamentRepository.findById(new TournamentId(year, id))
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "대회를 찾을 수 없습니다."));

        TournamentSnapshot tSnap = new TournamentSnapshot(
            year,
            id,
            t.getTournamentName(),
            t.getRegion(),
            t.getHostName(),
            t.getLocation(),
            t.getStartDate(),
            t.getEndDate(),
            t.getEntryFee(),
            t.getEventInfo(),
            t.getPrizeInfo(),
            t.getNotes(),
            t.getCapacity(),
            t.getRegistrationStart(),
            t.getRegistrationEnd(),
            t.getIsClosed(),
            t.getIsFinalized(),
            t.getFinalizedAt(),
            t.getCourtCount(),
            t.getAllowPublicResults(),
            t.getDefaultCompetitionType(),
            t.getStatus()
        );

        RuleSnapshot ruleSnap = ruleRepository.findById(new TournamentId(year, id))
            .map(r -> new RuleSnapshot(
                r.getBestOf(),
                r.getTargetScore(),
                Boolean.TRUE.equals(r.getDeuceEnabled()),
                r.getTimeoutCount(),
                r.getWinPoints(),
                r.getLossPoints(),
                r.getWalkoverLossPoints(),
                r.getForfeitLossPoints(),
                r.getTieBreakOrder(),
                Boolean.TRUE.equals(r.getIncludeWalkoverInStats())
            ))
            .orElse(null);

        List<Competition> comps = competitionRepository.findAll(
            Queries.<Competition>eq("tournamentYear", year).and(Queries.eq("tournamentId", id)),
            Sort.by(Sort.Direction.ASC, "competitionOrder", "competitionId")
        );

        List<CompetitionSnapshot> compSnaps = new ArrayList<>(comps.size());
        List<GroupSnapshot> groupSnaps = new ArrayList<>();
        List<EntrySnapshot> entrySnaps = new ArrayList<>();
        List<MatchSnapshot> matchSnaps = new ArrayList<>();
        List<AwardSnapshot> awardSnaps = new ArrayList<>();
        Set<Long> participatingMemberIds = new LinkedHashSet<>();

        for (Competition c : comps) {
            int cid = c.getCompetitionId();
            compSnaps.add(new CompetitionSnapshot(
                cid,
                c.getCompetitionName(),
                c.getCriteriaId(),
                c.getEventType(),
                c.getCompetitionType(),
                c.getMatchFormat(),
                c.getCompetitionOrder(),
                c.getHasGroups(),
                c.getPlayersPerGroup(),
                c.getDescription(),
                c.getStatus(),
                c.getDrawFormat(),
                c.getDrawGroupCount(),
                c.getDrawQualifyPerGroup(),
                c.getDrawBestOf(),
                c.getDrawTableCount(),
                c.getDrawSpreadSameClub(),
                Boolean.TRUE.equals(c.getDrawPlayAllSets()),
                Boolean.TRUE.equals(c.getAwardsConfirmed()),
                Boolean.TRUE.equals(c.getAwardsManuallyManaged())
            ));

            List<Group> cGroups = groupRepository.findAll(Queries.eq("competitionId", cid), Sort.by(Sort.Direction.ASC, "groupId"));
            for (Group g : cGroups) {
                groupSnaps.add(new GroupSnapshot(
                    g.getGroupId(),
                    cid,
                    g.getGroupName(),
                    g.getIsFinalized(),
                    g.getFinalizedAt(),
                    g.getTieBreakNote()
                ));
            }

            List<CompetitionEntry> cEntries = entryRepository.findByCompetitionIdOrderByEntryNoAscEntryIdAsc(cid);
            List<Long> entryIds = cEntries.stream().map(CompetitionEntry::getEntryId).toList();
            Map<Long, List<Long>> entryMembersMap = new HashMap<>();
            if (!entryIds.isEmpty()) {
                for (CompetitionEntryMember cem : entryMemberRepository.findByEntryIdInOrderByEntryIdAscMemberOrderAsc(entryIds)) {
                    entryMembersMap.computeIfAbsent(cem.getEntryId(), k -> new ArrayList<>()).add(cem.getMemberId());
                    participatingMemberIds.add(cem.getMemberId());
                }
            }
            for (CompetitionEntry ce : cEntries) {
                entrySnaps.add(new EntrySnapshot(
                    ce.getEntryId(),
                    cid,
                    ce.getEntryNo(),
                    ce.getEntryKind(),
                    ce.getTeamGenerationType(),
                    ce.getAutoBatchId(),
                    ce.getTeamNo(),
                    entryMembersMap.getOrDefault(ce.getEntryId(), List.of()),
                    ce.getEligibilityStatus(),
                    ce.getEligibilityMessage(),
                    Boolean.TRUE.equals(ce.getAttended()),
                    ce.getSeedNumber(),
                    ce.getNotes(),
                    ce.getGroupId(),
                    ce.getGroupOrder(),
                    ce.getGroupRank()
                ));
            }

            List<Match> cMatches = matchRepository.findAll(Queries.eq("competitionId", cid), Sort.by(Sort.Direction.ASC, "matchOrder", "matchId"));
            for (Match m : cMatches) {
                List<SetSnapshot> setSnaps = setScoreRepository.findAll(Queries.eq("matchId", m.getMatchId()), Sort.by(Sort.Direction.ASC, "setNumber"))
                    .stream()
                    .map(s -> new SetSnapshot(s.getSetNumber(), s.getSideAPoint(), s.getSideBPoint()))
                    .toList();
                matchSnaps.add(new MatchSnapshot(
                    m.getMatchId(),
                    cid,
                    m.getGroupId(),
                    m.getMatchCode(),
                    m.getStage(),
                    m.getRoundLabel(),
                    m.getRotation(),
                    m.getBestOf(),
                    m.getMatchRound(),
                    m.getMatchNumber(),
                    m.getMatchOrder(),
                    m.getCourtNumber(),
                    m.getStatus(),
                    m.getWinnerSide(),
                    m.getSideASets(),
                    m.getSideBSets(),
                    m.getTotalSets(),
                    m.getSideAEntryId(),
                    m.getSideBEntryId(),
                    m.getNextMatchId(),
                    m.getNextMatchSlot(),
                    m.getIsBye(),
                    m.getWalkoverReason(),
                    m.getNotes(),
                    m.getScheduledAt(),
                    m.getLocation(),
                    m.getRefereeName(),
                    m.getCalledAt(),
                    m.getStartedAt(),
                    m.getEndedAt(),
                    m.getCompletedAt(),
                    setSnaps
                ));
            }

            for (CompetitionAward a : awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(cid)) {
                awardSnaps.add(new AwardSnapshot(cid, a.getPlace(), a.getEntryId()));
            }
        }

        List<MemberSnapshot> memberSnaps = memberRepository.findAllById(participatingMemberIds).stream()
            .sorted(Comparator.comparingLong(Member::getMemberId))
            .map(m -> new MemberSnapshot(
                m.getMemberId(),
                m.getName(),
                m.getGender(),
                m.getDivision(),
                m.getOpenDivision(),
                m.getClubName(),
                m.getBirthYear(),
                Boolean.TRUE.equals(m.getIsLocal()),
                Boolean.TRUE.equals(m.getIsHopeEligible()),
                m.getNotes()
            ))
            .toList();

        return new TournamentBackupPayload(
            SCHEMA_VERSION,
            OffsetDateTime.now(SEOUL),
            tSnap,
            ruleSnap,
            memberSnaps,
            compSnaps,
            groupSnaps,
            entrySnaps,
            matchSnaps,
            awardSnaps
        );
    }

    @Transactional
    public TournamentRestoreResponse restore(String mode, TournamentBackupPayload payload) {
        String normalizedMode = (mode == null || mode.isBlank()) ? "copy" : mode.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("copy", "overwrite").contains(normalizedMode)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "mode 파라미터는 copy 또는 overwrite여야 합니다.");
        }
        if (payload == null || !SCHEMA_VERSION.equals(payload.schemaVersion()) || payload.tournament() == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "유효하지 않은 백업 스키마입니다. (지원 버전: " + SCHEMA_VERSION + ")");
        }
        TournamentSnapshot ts = payload.tournament();
        if (ts.endDate().isBefore(ts.startDate())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "종료일은 시작일 이후여야 합니다.");
        }
        boolean isOverwrite = "overwrite".equals(normalizedMode);
        if (isOverwrite && ts.tournamentId() == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "overwrite 모드에서는 백업 데이터의 tournamentId가 필수입니다.");
        }

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        LocalDate today = LocalDate.now(SEOUL);

        // 1. Restore / resolve members
        Map<Long, Long> memberIdMap = new HashMap<>();
        for (MemberSnapshot ms : nullSafe(payload.members())) {
            Long resolvedId = resolveOrCreateMember(ms, isOverwrite, now);
            if (ms.memberId() != null) {
                memberIdMap.put(ms.memberId(), resolvedId);
            }
        }

        // 2. Restore tournament
        int targetYear = ts.tournamentYear();
        int targetId;
        Tournament tournament;
        if (isOverwrite) {
            targetId = ts.tournamentId();
            TournamentId pk = new TournamentId(targetYear, targetId);
            Optional<Tournament> existing = tournamentRepository.findById(pk);
            if (existing.isPresent()) {
                tournament = existing.get();
                // Clean existing child competitions & rules
                List<Competition> oldComps = competitionRepository.findAll(
                    Queries.<Competition>eq("tournamentYear", targetYear).and(Queries.eq("tournamentId", targetId))
                );
                for (Competition oldComp : oldComps) {
                    List<Match> oldMatches = matchRepository.findAll(Queries.eq("competitionId", oldComp.getCompetitionId()));
                    for (Match om : oldMatches) {
                        om.setNextMatchId(null);
                        om.setNextMatchSlot(null);
                    }
                    matchRepository.flush();
                }
                competitionRepository.deleteAll(oldComps);
                competitionRepository.flush();
                ruleRepository.findById(pk).ifPresent(ruleRepository::delete);
                ruleRepository.flush();
            } else {
                tournament = new Tournament();
                tournament.setId(pk);
                em.createNativeQuery(
                    "select setval('tournament_id_seq', greatest((select last_value from tournament_id_seq), :tid), true)")
                    .setParameter("tid", targetId)
                    .getSingleResult();
            }
            applyTournamentSnapshot(ts, tournament, ts.tournamentName());
        } else {
            targetId = ((Number) em.createNativeQuery("select nextval('tournament_id_seq')").getSingleResult()).intValue();
            tournament = new Tournament();
            tournament.setId(new TournamentId(targetYear, targetId));
            applyTournamentSnapshot(ts, tournament, ts.tournamentName());
        }
        tournamentRepository.saveAndFlush(tournament);

        // 3. Restore rule if present
        if (payload.rule() != null) {
            RuleSnapshot rs = payload.rule();
            TournamentRule rule = new TournamentRule();
            rule.setId(new TournamentId(targetYear, targetId));
            rule.setBestOf(rs.bestOf());
            rule.setTargetScore(rs.targetScore());
            rule.setDeuceEnabled(rs.deuceEnabled());
            rule.setTimeoutCount(rs.timeoutCount());
            rule.setWinPoints(rs.winPoints());
            rule.setLossPoints(rs.lossPoints());
            rule.setWalkoverLossPoints(rs.walkoverLossPoints());
            rule.setForfeitLossPoints(rs.forfeitLossPoints());
            rule.setTieBreakOrder(rs.tieBreakOrder() != null ? rs.tieBreakOrder() : "HEAD_TO_HEAD,SET_DIFF,POINT_DIFF,ADMIN");
            rule.setIncludeWalkoverInStats(rs.includeWalkoverInStats());
            ruleRepository.saveAndFlush(rule);
        }

        // 4. Restore competitions
        Set<Integer> compsWithAwards = nullSafe(payload.awards()).stream()
            .map(AwardSnapshot::competitionId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Integer, Integer> compIdMap = new HashMap<>();
        for (CompetitionSnapshot cs : nullSafe(payload.competitions())) {
            Competition c = new Competition();
            c.setTournamentYear(targetYear);
            c.setTournamentId(targetId);
            c.setCompetitionName(cs.competitionName());
            c.setCriteriaId(cs.criteriaId() != null && criteriaRepository.existsById(cs.criteriaId()) ? cs.criteriaId() : null);
            c.setEventType(cs.eventType());
            c.setCompetitionType(cs.competitionType() != null ? cs.competitionType() : CompetitionType.GROUP_STAGE);
            c.setMatchFormat(cs.matchFormat() != null ? cs.matchFormat() : MatchFormat.SINGLES);
            c.setCompetitionOrder(cs.competitionOrder() != null ? cs.competitionOrder() : (compIdMap.size() + 1));
            c.setHasGroups(cs.hasGroups() != null ? cs.hasGroups() : "Y");
            c.setPlayersPerGroup(cs.playersPerGroup());
            c.setDescription(cs.description());
            c.setStatus(cs.status() != null ? cs.status() : Status.SCHEDULED);
            c.setDrawFormat(cs.drawFormat());
            c.setDrawGroupCount(cs.drawGroupCount());
            c.setDrawQualifyPerGroup(cs.drawQualifyPerGroup());
            c.setDrawBestOf(cs.drawBestOf());
            c.setDrawTableCount(cs.drawTableCount());
            c.setDrawSpreadSameClub(cs.drawSpreadSameClub());
            c.setDrawPlayAllSets(Boolean.TRUE.equals(cs.drawPlayAllSets()));
            c.setAwardsConfirmed(cs.awardsConfirmed());
            boolean manuallyManaged = cs.awardsManuallyManaged() != null
                ? cs.awardsManuallyManaged()
                : (cs.awardsConfirmed() || (cs.competitionId() != null && compsWithAwards.contains(cs.competitionId())));
            c.setAwardsManuallyManaged(manuallyManaged);
            competitionRepository.saveAndFlush(c);
            if (cs.competitionId() != null) {
                compIdMap.put(cs.competitionId(), c.getCompetitionId());
            }
        }

        // 5. Restore groups
        Map<Integer, Integer> groupIdMap = new HashMap<>();
        for (GroupSnapshot gs : nullSafe(payload.groups())) {
            Integer newCid = compIdMap.get(gs.competitionId());
            if (newCid == null) continue;
            Group g = new Group();
            g.setCompetitionId(newCid);
            g.setGroupName(gs.groupName());
            g.setIsFinalized(gs.isFinalized() != null ? gs.isFinalized() : "N");
            g.setFinalizedAt(gs.finalizedAt());
            g.setTieBreakNote(gs.tieBreakNote());
            g.setCreatDate(today);
            g.setUpDate(today);
            groupRepository.saveAndFlush(g);
            if (gs.groupId() != null) {
                groupIdMap.put(gs.groupId(), g.getGroupId());
            }
        }

        // 6. Restore entries + entry members
        Map<Long, Long> entryIdMap = new HashMap<>();
        for (EntrySnapshot es : nullSafe(payload.entries())) {
            Integer newCid = compIdMap.get(es.competitionId());
            if (newCid == null) continue;
            List<Long> oldMids = nullSafe(es.memberIds());
            String resolvedKind = es.entryKind();
            if (resolvedKind == null || resolvedKind.isBlank()) {
                resolvedKind = oldMids.size() <= 1 ? CompetitionEntry.KIND_INDIVIDUAL
                    : (oldMids.size() == 2 ? CompetitionEntry.KIND_PAIR : CompetitionEntry.KIND_TEAM);
            }
            String resolvedGenType = (es.teamGenerationType() != null && !es.teamGenerationType().isBlank())
                ? es.teamGenerationType() : CompetitionEntry.GEN_MANUAL;

            CompetitionEntry ce = new CompetitionEntry();
            ce.setCompetitionId(newCid);
            ce.setEntryNo(es.entryNo() != null ? es.entryNo() : (entryIdMap.size() + 1));
            ce.setEntryKind(resolvedKind);
            ce.setTeamGenerationType(resolvedGenType);
            ce.setAutoBatchId(es.autoBatchId());
            ce.setTeamNo(es.teamNo());
            ce.setEligibilityStatus(es.eligibilityStatus() != null ? es.eligibilityStatus() : "CONFIRMED");
            ce.setEligibilityMessage(es.eligibilityMessage());
            ce.setAttended(es.attended());
            ce.setSeedNumber(es.seedNumber());
            ce.setNotes(es.notes());
            ce.setGroupId(es.groupId() != null ? groupIdMap.get(es.groupId()) : null);
            ce.setGroupOrder(es.groupOrder());
            ce.setGroupRank(es.groupRank());
            ce.setCreatedAt(now);
            ce.setUpdatedAt(now);
            entryRepository.saveAndFlush(ce);
            if (es.entryId() != null) {
                entryIdMap.put(es.entryId(), ce.getEntryId());
            }

            for (int i = 0; i < oldMids.size(); i++) {
                Long newMid = memberIdMap.get(oldMids.get(i));
                if (newMid == null && memberRepository.existsById(oldMids.get(i))) {
                    newMid = oldMids.get(i);
                }
                if (newMid == null) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR,
                        "백업 엔트리가 참조하는 회원이 누락되었습니다: memberId=" + oldMids.get(i));
                }
                CompetitionEntryMember link = new CompetitionEntryMember();
                link.setEntryId(ce.getEntryId());
                link.setMemberId(newMid);
                link.setMemberOrder(i + 1);
                entryMemberRepository.save(link);
            }
        }
        entryMemberRepository.flush();

        // 7. Restore matches (2-pass for nextMatchId) & sets
        Map<Integer, Match> savedMatchesByOldId = new LinkedHashMap<>();
        int restoredSets = 0;
        List<MatchSnapshot> matchSnapshots = nullSafe(payload.matches());
        for (MatchSnapshot ms : matchSnapshots) {
            Integer newCid = compIdMap.get(ms.competitionId());
            if (newCid == null) continue;
            Match m = new Match();
            m.setCompetitionId(newCid);
            m.setGroupId(ms.groupId() != null ? groupIdMap.get(ms.groupId()) : null);
            m.setMatchCode(ms.matchCode());
            m.setStage(ms.stage());
            m.setRoundLabel(ms.roundLabel());
            m.setRotation(ms.rotation());
            m.setBestOf(ms.bestOf());
            m.setMatchRound(ms.matchRound());
            m.setMatchNumber(ms.matchNumber());
            m.setMatchOrder(ms.matchOrder());
            m.setCourtNumber(ms.courtNumber());
            m.setStatus(ms.status() != null ? ms.status() : Status.SCHEDULED);
            m.setWinnerSide(ms.winnerSide());
            m.setSideASets(ms.sideASets() != null ? ms.sideASets() : 0);
            m.setSideBSets(ms.sideBSets() != null ? ms.sideBSets() : 0);
            m.setTotalSets(ms.totalSets() != null ? ms.totalSets() : 0);
            m.setSideAEntryId(ms.sideAEntryId() != null ? entryIdMap.get(ms.sideAEntryId()) : null);
            m.setSideBEntryId(ms.sideBEntryId() != null ? entryIdMap.get(ms.sideBEntryId()) : null);
            m.setIsBye(ms.isBye() != null ? ms.isBye() : "N");
            m.setWalkoverReason(ms.walkoverReason());
            m.setNotes(ms.notes());
            m.setScheduledAt(ms.scheduledAt());
            m.setLocation(ms.location());
            m.setRefereeName(ms.refereeName());
            m.setCalledAt(ms.calledAt());
            m.setStartedAt(ms.startedAt());
            m.setEndedAt(ms.endedAt());
            m.setCompletedAt(ms.completedAt());
            matchRepository.saveAndFlush(m);

            if (ms.matchId() != null) {
                savedMatchesByOldId.put(ms.matchId(), m);
            }

            for (SetSnapshot ss : nullSafe(ms.sets())) {
                SetScore sc = new SetScore();
                sc.setMatchId(m.getMatchId());
                sc.setSetNumber(ss.setNumber());
                sc.setSideAPoint(ss.sideAPoint());
                sc.setSideBPoint(ss.sideBPoint());
                setScoreRepository.save(sc);
                restoredSets++;
            }
        }
        setScoreRepository.flush();

        // Pass 2: link nextMatchId & nextMatchSlot
        for (MatchSnapshot ms : matchSnapshots) {
            if (ms.matchId() != null && ms.nextMatchId() != null) {
                Match src = savedMatchesByOldId.get(ms.matchId());
                Match dst = savedMatchesByOldId.get(ms.nextMatchId());
                if (src != null && dst != null) {
                    src.setNextMatchId(dst.getMatchId());
                    src.setNextMatchSlot(ms.nextMatchSlot());
                }
            }
        }
        matchRepository.flush();

        // 8. Restore awards
        int restoredAwards = 0;
        for (AwardSnapshot as : nullSafe(payload.awards())) {
            Integer newCid = compIdMap.get(as.competitionId());
            Long newEid = entryIdMap.get(as.entryId());
            if (newCid == null || newEid == null) continue;
            CompetitionAward award = new CompetitionAward();
            award.setCompetitionId(newCid);
            award.setPlace(as.place());
            award.setEntryId(newEid);
            award.setCreatedAt(now);
            awardRepository.save(award);
            restoredAwards++;
        }
        awardRepository.flush();

        return new TournamentRestoreResponse(
            SCHEMA_VERSION,
            normalizedMode,
            targetYear,
            targetId,
            tournament.getTournamentName(),
            memberIdMap.size(),
            compIdMap.size(),
            groupIdMap.size(),
            entryIdMap.size(),
            savedMatchesByOldId.size(),
            restoredSets,
            restoredAwards
        );
    }

    private Long resolveOrCreateMember(MemberSnapshot ms, boolean isOverwrite, OffsetDateTime now) {
        String normalizedOpenDivision = (ms.openDivision() != null && !ms.openDivision().isBlank())
            ? ms.openDivision().trim() : null;
        if (ms.memberId() != null) {
            Optional<Member> byId = memberRepository.findById(ms.memberId());
            if (byId.isPresent()
                && Objects.equals(byId.get().getName(), ms.name())
                && Objects.equals(byId.get().getGender(), ms.gender())) {
                Member m = byId.get();
                if (isOverwrite) {
                    m.setDivision(ms.division());
                    m.setOpenDivision(normalizedOpenDivision);
                    m.setClubName(ms.clubName());
                    m.setBirthYear(ms.birthYear());
                    m.setIsLocal(ms.isLocal());
                    m.setIsHopeEligible(ms.isHopeEligible());
                    m.setNotes(ms.notes());
                    m.setUpdatedAt(now);
                    memberRepository.saveAndFlush(m);
                }
                return m.getMemberId();
            }
        }
        Member created = new Member();
        created.setName(ms.name());
        created.setGender(ms.gender());
        created.setDivision(ms.division());
        created.setOpenDivision(normalizedOpenDivision);
        created.setClubName(ms.clubName());
        created.setBirthYear(ms.birthYear());
        created.setIsLocal(ms.isLocal());
        created.setIsHopeEligible(ms.isHopeEligible());
        created.setNotes(ms.notes());
        created.setCreatedAt(now);
        created.setUpdatedAt(now);
        return memberRepository.saveAndFlush(created).getMemberId();
    }

    private void applyTournamentSnapshot(TournamentSnapshot ts, Tournament target, String name) {
        target.setTournamentName(name);
        target.setRegion(ts.region());
        target.setHostName(ts.hostName());
        target.setLocation(ts.location());
        target.setStartDate(ts.startDate());
        target.setEndDate(ts.endDate());
        target.setEntryFee(ts.entryFee());
        target.setEventInfo(ts.eventInfo());
        target.setPrizeInfo(ts.prizeInfo());
        target.setNotes(ts.notes());
        target.setCapacity(ts.capacity());
        target.setRegistrationStart(ts.registrationStart());
        target.setRegistrationEnd(ts.registrationEnd());
        target.setIsClosed(ts.isClosed() != null ? ts.isClosed() : "N");
        target.setIsFinalized(ts.isFinalized() != null ? ts.isFinalized() : "N");
        target.setFinalizedAt(ts.finalizedAt());
        target.setCourtCount(ts.courtCount() != null ? ts.courtCount() : 8);
        target.setAllowPublicResults(ts.allowPublicResults() == null || ts.allowPublicResults());
        target.setDefaultCompetitionType(ts.defaultCompetitionType() != null ? ts.defaultCompetitionType() : "GROUP_STAGE");
        target.setStatus(ts.status() != null ? ts.status() : Status.SCHEDULED);
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
