package com.tabletennis.app.domain.draw;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.draw.dto.DrawGenerateRequest;
import com.tabletennis.app.domain.draw.dto.DrawGroupsUpdateRequest;
import com.tabletennis.app.domain.draw.dto.DrawResponse;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryMember;
import com.tabletennis.app.domain.entry.CompetitionEntryMemberRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.match.MatchService;
import com.tabletennis.app.domain.match.dto.MatchResponse;
import com.tabletennis.app.domain.member.Member;
import com.tabletennis.app.domain.member.MemberRepository;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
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
public class CompetitionDrawService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final CompetitionRepository competitionRepository;
    private final CompetitionGuard competitionGuard;
    private final CompetitionEntryRepository entryRepository;
    private final CompetitionEntryMemberRepository entryMemberRepository;
    private final CompetitionEntryService entryService;
    private final MemberRepository memberRepository;
    private final GroupRepository groupRepository;
    private final MatchRepository matchRepository;
    private final SetScoreRepository setScoreRepository;
    private final MatchService matchService;
    private final EntityManager em;

    private boolean isCompletedRealMatch(Match m) {
        return !"Y".equals(m.getIsBye()) && (m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER);
    }

    private String resolveStage(Match m) {
        if (m.getStage() != null) return m.getStage();
        return m.getGroupId() != null ? "GROUP" : "KNOCKOUT";
    }

    private boolean hasMatchScoreOrWinner(Match m) {
        return m.getWinnerSide() != null
            || (m.getSideASets() != null && m.getSideASets() > 0)
            || (m.getSideBSets() != null && m.getSideBSets() > 0)
            || (m.getTotalSets() != null && m.getTotalSets() > 0);
    }

    private boolean hasGroupMatchRecords(List<Match> matches) {
        List<Match> groupMatches = matches.stream()
            .filter(m -> !"Y".equals(m.getIsBye()) && "GROUP".equals(resolveStage(m)))
            .toList();
        if (groupMatches.isEmpty()) return false;
        boolean statusOrScore = groupMatches.stream().anyMatch(m ->
            m.getStatus() == Status.COMPLETED
                || m.getStatus() == Status.IN_PROGRESS
                || m.getStatus() == Status.WALKOVER
                || hasMatchScoreOrWinner(m)
        );
        if (statusOrScore) return true;
        List<Integer> matchIds = groupMatches.stream().map(Match::getMatchId).filter(Objects::nonNull).toList();
        return !matchIds.isEmpty() && setScoreRepository.existsByMatchIdIn(matchIds);
    }

    private boolean hasKnockoutInProgress(List<Match> matches) {
        List<Match> knockoutMatches = matches.stream()
            .filter(m -> !"Y".equals(m.getIsBye()) && "KNOCKOUT".equals(resolveStage(m)))
            .toList();
        if (knockoutMatches.isEmpty()) return false;
        boolean statusOrScore = knockoutMatches.stream().anyMatch(m ->
            m.getStatus() == Status.CALLED
                || m.getStatus() == Status.IN_PROGRESS
                || m.getStatus() == Status.COMPLETED
                || m.getStatus() == Status.WALKOVER
                || hasMatchScoreOrWinner(m)
        );
        if (statusOrScore) return true;
        List<Integer> matchIds = knockoutMatches.stream().map(Match::getMatchId).filter(Objects::nonNull).toList();
        return !matchIds.isEmpty() && setScoreRepository.existsByMatchIdIn(matchIds);
    }

    public DrawResponse getDraw(int competitionId) {
        Competition c = competitionRepository.findById(competitionId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "종목을 찾을 수 없습니다."));

        boolean isTeamComp = entryService.isTeamCompetition(c);
        long manualIndividualCount = entryRepository.countByCompetitionIdAndEntryKindAndTeamGenerationType(
            competitionId, CompetitionEntry.KIND_INDIVIDUAL, CompetitionEntry.GEN_MANUAL
        );
        boolean individualTeamMode = isTeamComp && manualIndividualCount > 0;
        long attendedIndividualCount = individualTeamMode
            ? entryRepository.countByCompetitionIdAndEntryKindAndTeamGenerationTypeAndAttendedTrue(
                competitionId, CompetitionEntry.KIND_INDIVIDUAL, CompetitionEntry.GEN_MANUAL)
            : 0L;

        Optional<List<Integer>> expectedSizesOpt = individualTeamMode
            ? computeAutoTeamSizes((int) attendedIndividualCount)
            : Optional.empty();
        List<Integer> expectedAutoTeamSizes = expectedSizesOpt.orElse(List.of());
        Integer expectedAutoTeamCount = expectedSizesOpt.map(List::size).orElse(null);
        boolean autoTeamFormationPossible = expectedSizesOpt.isPresent();

        List<Group> groups = groupRepository.findAll(
            Queries.eq("competitionId", competitionId),
            Sort.by(Sort.Direction.ASC, "groupId")
        );
        List<Match> allMatches = matchRepository.findAll(
            Queries.eq("competitionId", competitionId),
            Sort.by(Sort.Direction.ASC, "matchOrder", "matchId")
        );

        boolean hasDraw = !groups.isEmpty() || !allMatches.isEmpty();
        long attendedCount;
        if (individualTeamMode) {
            long autoTeamCount = entryRepository.countByCompetitionIdAndTeamGenerationTypeAndAttendedTrue(
                competitionId, CompetitionEntry.GEN_AUTO
            );
            attendedCount = hasDraw && autoTeamCount > 0 ? autoTeamCount : attendedIndividualCount;
        } else {
            attendedCount = entryRepository.countByCompetitionIdAndTeamGenerationTypeAndAttendedTrue(
                competitionId, CompetitionEntry.GEN_MANUAL
            );
        }

        Map<Integer, List<MatchResponse>> matchesByGroup = new HashMap<>();
        TreeMap<Integer, List<MatchResponse>> knockoutByRound = new TreeMap<>();
        Map<Integer, String> knockoutRoundLabels = new HashMap<>();

        for (Match m : allMatches) {
            MatchResponse mr = matchService.response(m);
            if ("GROUP".equals(mr.stage()) && m.getGroupId() != null) {
                matchesByGroup.computeIfAbsent(m.getGroupId(), k -> new ArrayList<>()).add(mr);
            } else {
                int rd = m.getMatchRound() != null ? m.getMatchRound() : 1;
                knockoutByRound.computeIfAbsent(rd, k -> new ArrayList<>()).add(mr);
                if (m.getRoundLabel() != null) {
                    knockoutRoundLabels.putIfAbsent(rd, m.getRoundLabel());
                }
            }
        }

        List<DrawResponse.DrawGroupItem> groupItems = new ArrayList<>(groups.size());
        for (Group g : groups) {
            List<CompetitionEntry> gEntries = entryRepository.findByGroupIdOrderByGroupOrderAscEntryNoAsc(g.getGroupId());
            List<EntryResponse> entryResponses = entryService.toResponses(gEntries);
            groupItems.add(new DrawResponse.DrawGroupItem(
                g.getGroupId(),
                g.getGroupName(),
                entryResponses,
                matchesByGroup.getOrDefault(g.getGroupId(), List.of())
            ));
        }

        List<DrawResponse.DrawKnockoutRound> knockoutRounds = new ArrayList<>();
        for (var e : knockoutByRound.entrySet()) {
            knockoutRounds.add(new DrawResponse.DrawKnockoutRound(
                e.getKey(),
                knockoutRoundLabels.getOrDefault(e.getKey(), e.getKey() + "R"),
                e.getValue()
            ));
        }

        DrawResponse.DrawSettings settings = new DrawResponse.DrawSettings(
            c.getDrawFormat() != null ? c.getDrawFormat() : "GROUP_THEN_KNOCKOUT",
            c.getDrawGroupCount() != null ? c.getDrawGroupCount() : (groups.isEmpty() ? 2 : groups.size()),
            c.getDrawQualifyPerGroup() != null ? c.getDrawQualifyPerGroup() : 2,
            c.getDrawBestOf() != null ? c.getDrawBestOf() : 5,
            c.getDrawTableCount() != null ? c.getDrawTableCount() : 2,
            c.getDrawSpreadSameClub() == null || c.getDrawSpreadSameClub(),
            Boolean.TRUE.equals(c.getDrawPlayAllSets())
        );

        return new DrawResponse(
            competitionId,
            c.getCompetitionName(),
            hasDraw,
            attendedCount,
            individualTeamMode,
            attendedIndividualCount,
            expectedAutoTeamCount,
            autoTeamFormationPossible,
            expectedAutoTeamSizes,
            settings,
            groupItems,
            knockoutRounds
        );
    }

    @Transactional
    public DrawResponse generateDraw(int competitionId, DrawGenerateRequest req) {
        Competition c = competitionGuard.lock(competitionId);

        String format = (req != null && req.format() != null) ? req.format() : "GROUP_THEN_KNOCKOUT";
        int bestOf = (req != null && req.bestOf() != null) ? req.bestOf() : 5;
        if (!Set.of(3, 5, 7, 8, 9).contains(bestOf)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "bestOf는 3, 5, 7, 8, 9 중 하나여야 합니다.");
        }
        int tableCount = (req != null && req.tableCount() != null) ? req.tableCount() : 2;
        int qualifyPerGroup = (req != null && req.qualifyPerGroup() != null) ? req.qualifyPerGroup() : 2;
        boolean spreadSameClub = (req == null || req.spreadSameClub() == null) || req.spreadSameClub();
        boolean playAllSets = req != null && Boolean.TRUE.equals(req.playAllSets());
        boolean regenerate = (req == null || req.regenerate() == null) || req.regenerate();
        boolean force = req != null && Boolean.TRUE.equals(req.force());
        List<List<Long>> manualTeamsReq = (req != null && req.manualTeams() != null && !req.manualTeams().isEmpty())
            ? req.manualTeams() : null;

        List<CompetitionEntry> allEntries = entryRepository.findByCompetitionIdOrderByEntryNoAscEntryIdAsc(competitionId);
        List<CompetitionEntry> manualEntries = allEntries.stream()
            .filter(e -> CompetitionEntry.GEN_MANUAL.equals(e.getTeamGenerationType()))
            .toList();
        List<CompetitionEntry> autoEntries = allEntries.stream()
            .filter(e -> CompetitionEntry.GEN_AUTO.equals(e.getTeamGenerationType()))
            .toList();
        List<CompetitionEntry> manualIndividuals = manualEntries.stream()
            .filter(e -> CompetitionEntry.KIND_INDIVIDUAL.equals(e.getEntryKind()))
            .toList();
        List<CompetitionEntry> manualTeams = manualEntries.stream()
            .filter(e -> CompetitionEntry.KIND_TEAM.equals(e.getEntryKind()))
            .toList();

        boolean isTeamComp = entryService.isTeamCompetition(c);
        if (isTeamComp && !manualIndividuals.isEmpty() && !manualTeams.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT,
                "단체전 종목에 개인 선등록과 수동 팀 등록이 혼합되어 있어 대진표를 생성할 수 없습니다.");
        }
        boolean individualTeamMode = isTeamComp && !manualIndividuals.isEmpty();

        if (!individualTeamMode && manualTeamsReq != null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "manualTeams는 개인 선등록 방식의 단체전 종목에서만 사용할 수 있습니다.");
        }

        List<Match> existingMatches = matchRepository.findAll(Queries.eq("competitionId", competitionId));
        List<Group> existingGroups = groupRepository.findAll(Queries.eq("competitionId", competitionId));

        if (!existingMatches.isEmpty() || !existingGroups.isEmpty()) {
            boolean hasCompleted = existingMatches.stream().anyMatch(this::isCompletedRealMatch);
            if (hasCompleted && !force) {
                throw new ApiException(ErrorCode.CONFLICT,
                    "이미 완료된 경기가 존재합니다. 기존 결과를 삭제하고 재생성하려면 force=true로 요청하세요.");
            }
            if (!hasCompleted && !regenerate && !force) {
                throw new ApiException(ErrorCode.CONFLICT,
                    "이미 생성된 대진표가 존재합니다. 재생성하려면 regenerate=true로 요청하세요.");
            }
        }

        boolean useGroups = "GROUP_THEN_KNOCKOUT".equals(format) || "GROUP_ONLY".equals(format) || "ROUND_ROBIN".equals(format);
        boolean useKnockout = "GROUP_THEN_KNOCKOUT".equals(format) || "KNOCKOUT_ONLY".equals(format) || "SINGLE_ELIMINATION".equals(format);

        List<CompetitionEntry> attended;
        if (individualTeamMode) {
            List<CompetitionEntry> attendedIndividuals = manualIndividuals.stream()
                .filter(e -> Boolean.TRUE.equals(e.getAttended()))
                .toList();
            List<List<PlayerSeed>> plannedTeams = planTeamsForIndividualMode(c, attendedIndividuals, manualTeamsReq);

            int plannedTeamCount = plannedTeams.size();
            int groupCountCheck = "ROUND_ROBIN".equals(format) ? 1
                : ((req != null && req.groupCount() != null) ? req.groupCount() : Math.min(2, plannedTeamCount));
            if (useGroups && groupCountCheck > plannedTeamCount) {
                throw new ApiException(ErrorCode.UNPROCESSABLE_ENTITY,
                    "편성된 팀 수(" + plannedTeamCount + ")보다 많은 조(" + groupCountCheck + ")를 편성할 수 없습니다.");
            }

            if (!existingMatches.isEmpty() || !existingGroups.isEmpty() || !autoEntries.isEmpty()) {
                wipeDrawInternal(c, allEntries, existingGroups, existingMatches);
            }
            attended = persistAutoFormedTeams(competitionId, plannedTeams);
        } else {
            attended = manualEntries.stream()
                .filter(e -> Boolean.TRUE.equals(e.getAttended()))
                .toList();
            if (attended.size() < 2) {
                throw new ApiException(ErrorCode.UNPROCESSABLE_ENTITY,
                    "출석 확인(attended=true)된 참가 엔트리가 최소 2팀 이상이어야 대진표를 생성할 수 있습니다.");
            }
            int groupCountCheck = "ROUND_ROBIN".equals(format) ? 1
                : ((req != null && req.groupCount() != null) ? req.groupCount() : Math.min(2, attended.size()));
            if (useGroups && groupCountCheck > attended.size()) {
                throw new ApiException(ErrorCode.UNPROCESSABLE_ENTITY,
                    "출석 엔트리 수(" + attended.size() + ")보다 많은 조(" + groupCountCheck + ")를 편성할 수 없습니다.");
            }
            if (!existingMatches.isEmpty() || !existingGroups.isEmpty() || !autoEntries.isEmpty()) {
                wipeDrawInternal(c, allEntries, existingGroups, existingMatches);
            }
        }

        int groupCount = "ROUND_ROBIN".equals(format) ? 1
            : ((req != null && req.groupCount() != null) ? req.groupCount() : Math.min(2, attended.size()));

        // Order entries: fixed seeds first, then entryNo order
        List<CompetitionEntry> seeded = new ArrayList<>();
        List<CompetitionEntry> unseeded = new ArrayList<>();
        for (CompetitionEntry e : attended) {
            if (e.getSeedNumber() != null) seeded.add(e);
            else unseeded.add(e);
        }
        seeded.sort(Comparator.comparingInt(CompetitionEntry::getSeedNumber).thenComparingInt(CompetitionEntry::getEntryNo));
        List<CompetitionEntry> ordered = new ArrayList<>(attended.size());
        ordered.addAll(seeded);
        ordered.addAll(unseeded);

        int orderSeq = 1;
        int maxRotationUsed = 0;
        LocalDate today = LocalDate.now(SEOUL);

        if (useGroups) {
            List<List<CompetitionEntry>> buckets = new ArrayList<>(groupCount);
            for (int i = 0; i < groupCount; i++) buckets.add(new ArrayList<>());

            if (spreadSameClub && groupCount > 1) {
                Map<Long, Set<String>> entryClubs = new HashMap<>();
                for (CompetitionEntry e : ordered) {
                    entryClubs.put(e.getEntryId(), entryService.clubsForEntry(e.getEntryId()));
                }
                for (CompetitionEntry e : ordered) {
                    Set<String> clubs = entryClubs.getOrDefault(e.getEntryId(), Set.of());
                    int bestBucket = 0;
                    int bestSize = Integer.MAX_VALUE;
                    int bestOverlap = Integer.MAX_VALUE;
                    for (int b = 0; b < groupCount; b++) {
                        int bSize = buckets.get(b).size();
                        int overlap = 0;
                        if (!clubs.isEmpty()) {
                            for (CompetitionEntry ex : buckets.get(b)) {
                                for (String cName : entryClubs.getOrDefault(ex.getEntryId(), Set.of())) {
                                    if (clubs.contains(cName)) overlap++;
                                }
                            }
                        }
                        // Prioritize balanced group size (within 1) and minimal club overlap
                        if (bSize < bestSize - 1
                            || (Math.abs(bSize - bestSize) <= 1 && overlap < bestOverlap)
                            || (overlap == bestOverlap && bSize < bestSize)) {
                            bestBucket = b;
                            bestSize = bSize;
                            bestOverlap = overlap;
                        }
                    }
                    buckets.get(bestBucket).add(e);
                }
                // Rebalance if any two buckets differ in size by > 1
                rebalanceBuckets(buckets);
            } else {
                for (int i = 0; i < ordered.size(); i++) {
                    int offset = i % groupCount;
                    int target = (i / groupCount) % 2 == 0 ? offset : (groupCount - 1 - offset);
                    buckets.get(target).add(ordered.get(i));
                }
            }

            List<Group> createdGroups = new ArrayList<>(groupCount);
            for (int i = 0; i < groupCount; i++) {
                Group g = new Group();
                g.setCompetitionId(competitionId);
                g.setGroupName(groupLabel(i));
                g.setIsFinalized("N");
                g.setCreatDate(today);
                g.setUpDate(today);
                groupRepository.saveAndFlush(g);
                createdGroups.add(g);

                List<CompetitionEntry> gList = buckets.get(i);
                for (int idx = 0; idx < gList.size(); idx++) {
                    CompetitionEntry ce = gList.get(idx);
                    ce.setGroupId(g.getGroupId());
                    ce.setGroupOrder(idx + 1);
                    ce.setGroupRank(null);
                }
            }
            entryRepository.flush();

            // Generate round-robin pairings per group using Berger circle algorithm
            List<List<List<Pairing>>> groupRounds = new ArrayList<>(groupCount);
            int maxRounds = 0;
            for (int i = 0; i < groupCount; i++) {
                List<List<Pairing>> rounds = bergerRounds(createdGroups.get(i), buckets.get(i));
                groupRounds.add(rounds);
                maxRounds = Math.max(maxRounds, rounds.size());
            }

            // Interleave round by round across groups and assign L-01.., rotation, courtNumber
            List<RotationSlot> rotations = new ArrayList<>();
            int lSeq = 1;
            for (int r = 0; r < maxRounds; r++) {
                for (int gIdx = 0; gIdx < groupCount; gIdx++) {
                    List<List<Pairing>> gRds = groupRounds.get(gIdx);
                    if (r >= gRds.size()) continue;
                    for (Pairing p : gRds.get(r)) {
                        int rotIdx = assignRotation(rotations, tableCount, p.sideA.getEntryId(), p.sideB.getEntryId());
                        int rotationNo = rotIdx + 1;
                        int courtNo = rotations.get(rotIdx).count;
                        maxRotationUsed = Math.max(maxRotationUsed, rotationNo);

                        Match m = new Match();
                        m.setCompetitionId(competitionId);
                        m.setGroupId(p.group.getGroupId());
                        m.setStage("GROUP");
                        m.setMatchCode(String.format("L-%02d", lSeq));
                        m.setRoundLabel(p.group.getGroupName() + " " + (r + 1) + "R");
                        m.setMatchRound(r + 1);
                        m.setMatchNumber(lSeq);
                        m.setMatchOrder(orderSeq++);
                        m.setRotation(rotationNo);
                        m.setCourtNumber(courtNo);
                        m.setBestOf(bestOf);
                        m.setSideAEntryId(p.sideA.getEntryId());
                        m.setSideBEntryId(p.sideB.getEntryId());
                        m.setStatus(Status.SCHEDULED);
                        m.setSideASets(0);
                        m.setSideBSets(0);
                        m.setTotalSets(0);
                        m.setIsBye("N");
                        matchRepository.save(m);
                        lSeq++;
                    }
                }
            }
            matchRepository.flush();

            if (useKnockout) {
                int totalQualifiers = 0;
                for (List<CompetitionEntry> b : buckets) {
                    totalQualifiers += Math.min(b.size(), qualifyPerGroup);
                }
                if (totalQualifiers >= 2) {
                    createKnockoutShell(competitionId, totalQualifiers, bestOf, tableCount, maxRotationUsed, orderSeq, List.of());
                }
            }
        } else if (useKnockout) {
            createKnockoutShell(competitionId, ordered.size(), bestOf, tableCount, 0, orderSeq, ordered);
        }

        c.setDrawFormat(format);
        c.setDrawGroupCount(useGroups ? groupCount : 0);
        c.setDrawQualifyPerGroup(useGroups ? qualifyPerGroup : null);
        c.setDrawBestOf(bestOf);
        c.setDrawTableCount(tableCount);
        c.setDrawSpreadSameClub(spreadSameClub);
        c.setDrawPlayAllSets(playAllSets);
        c.setHasGroups(useGroups ? "Y" : "N");
        c.setStatus(Status.IN_PROGRESS);
        competitionRepository.saveAndFlush(c);

        return getDraw(competitionId);
    }

    @Transactional
    public DrawResponse updateDrawGroups(int competitionId, DrawGroupsUpdateRequest request) {
        Competition c = competitionGuard.lock(competitionId);
        if (request == null || request.groups() == null || request.groups().isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "groups는 비어 있을 수 없습니다.");
        }

        List<Group> existingGroups = groupRepository.findAll(
            Queries.eq("competitionId", competitionId),
            Sort.by(Sort.Direction.ASC, "groupId")
        );
        if (existingGroups.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "수정할 조 편성이 존재하지 않습니다.");
        }

        List<Match> existingMatches = matchRepository.findAll(
            Queries.eq("competitionId", competitionId),
            Sort.by(Sort.Direction.ASC, "matchOrder", "matchId")
        );

        if (hasKnockoutInProgress(existingMatches)) {
            throw new ApiException(ErrorCode.CONFLICT,
                "본선 토너먼트 대진이 진행 중이어서 대진표를 수정할 수 없습니다.");
        }

        Map<Integer, Group> groupMap = existingGroups.stream()
            .collect(Collectors.toMap(Group::getGroupId, g -> g, (a, b) -> a, LinkedHashMap::new));

        Map<Integer, List<Long>> requestedByGroupId = new LinkedHashMap<>();
        Set<Long> requestedEntryIds = new HashSet<>();
        for (DrawGroupsUpdateRequest.GroupAssignment ga : request.groups()) {
            if (ga == null || ga.groupId() == null) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "groupId는 필수입니다.");
            }
            if (!groupMap.containsKey(ga.groupId())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "해당 종목에 속하지 않는 groupId입니다: " + ga.groupId());
            }
            if (requestedByGroupId.containsKey(ga.groupId())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "중복된 groupId가 포함되어 있습니다: " + ga.groupId());
            }
            List<Long> entryIds = ga.entryIds();
            if (entryIds == null || entryIds.size() < 2) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "각 조에는 최소 2개 이상의 엔트리가 포함되어야 합니다.");
            }
            for (Long entryId : entryIds) {
                if (entryId == null) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "entryId는 null일 수 없습니다.");
                }
                if (!requestedEntryIds.add(entryId)) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR,
                        "중복된 entryId가 포함되어 있습니다: " + entryId);
                }
            }
            requestedByGroupId.put(ga.groupId(), entryIds);
        }

        if (!requestedByGroupId.keySet().equals(groupMap.keySet())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "요청된 조 목록이 종목의 전체 조 목록과 일치하지 않습니다.");
        }

        List<CompetitionEntry> allEntries = entryRepository.findByCompetitionIdOrderByEntryNoAscEntryIdAsc(competitionId);
        Map<Long, CompetitionEntry> assignedEntryMap = allEntries.stream()
            .filter(e -> e.getGroupId() != null && groupMap.containsKey(e.getGroupId()))
            .collect(Collectors.toMap(CompetitionEntry::getEntryId, e -> e));

        if (!requestedEntryIds.equals(assignedEntryMap.keySet())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "요청된 엔트리 집합이 현재 종목에 편성된 전체 엔트리와 일치하지 않습니다.");
        }

        List<Group> changedGroups = new ArrayList<>();
        Set<Integer> changedGroupIds = new HashSet<>();
        for (Group g : existingGroups) {
            List<Long> oldOrder = entryRepository.findByGroupIdOrderByGroupOrderAscEntryNoAsc(g.getGroupId()).stream()
                .map(CompetitionEntry::getEntryId)
                .toList();
            List<Long> newOrder = requestedByGroupId.get(g.getGroupId());
            if (!oldOrder.equals(newOrder)) {
                changedGroups.add(g);
                changedGroupIds.add(g.getGroupId());
            }
        }

        if (changedGroups.isEmpty()) {
            return getDraw(competitionId);
        }

        LocalDate today = LocalDate.now(SEOUL);
        for (Group g : changedGroups) {
            g.setIsFinalized("N");
            g.setFinalizedAt(null);
            g.setTieBreakNote(null);
            g.setUpDate(today);
            groupRepository.save(g);

            List<Long> newOrder = requestedByGroupId.get(g.getGroupId());
            for (int idx = 0; idx < newOrder.size(); idx++) {
                CompetitionEntry ce = assignedEntryMap.get(newOrder.get(idx));
                ce.setGroupId(g.getGroupId());
                ce.setGroupOrder(idx + 1);
                ce.setGroupRank(null);
            }
        }
        groupRepository.flush();
        entryRepository.flush();

        List<Match> groupMatchesToDelete = new ArrayList<>();
        List<Match> preservedGroupMatches = new ArrayList<>();
        List<Match> knockoutMatches = new ArrayList<>();
        for (Match m : existingMatches) {
            if ("GROUP".equals(resolveStage(m)) && m.getGroupId() != null) {
                if (changedGroupIds.contains(m.getGroupId())) {
                    groupMatchesToDelete.add(m);
                } else {
                    preservedGroupMatches.add(m);
                }
            } else {
                knockoutMatches.add(m);
            }
        }

        for (Match m : groupMatchesToDelete) {
            m.setNextMatchId(null);
            m.setNextMatchSlot(null);
            m.setGroupId(null);
            setScoreRepository.deleteAll(setScoreRepository.findAll(Queries.eq("matchId", m.getMatchId())));
        }
        setScoreRepository.flush();
        matchRepository.flush();
        matchRepository.deleteAll(groupMatchesToDelete);
        matchRepository.flush();

        int bestOf = c.getDrawBestOf() != null ? c.getDrawBestOf() : 5;
        int tableCount = c.getDrawTableCount() != null ? c.getDrawTableCount() : 2;

        List<RotationSlot> rotations = new ArrayList<>();
        for (Match pm : preservedGroupMatches) {
            int rot = pm.getRotation() != null && pm.getRotation() > 0 ? pm.getRotation() : 1;
            while (rotations.size() < rot) {
                rotations.add(new RotationSlot());
            }
            RotationSlot slot = rotations.get(rot - 1);
            slot.count++;
            if (pm.getCourtNumber() != null) {
                slot.usedCourts.add(pm.getCourtNumber());
            }
            if (pm.getSideAEntryId() != null) slot.busyEntries.add(pm.getSideAEntryId());
            if (pm.getSideBEntryId() != null) slot.busyEntries.add(pm.getSideBEntryId());
        }

        int lSeq = preservedGroupMatches.stream()
            .mapToInt(m -> m.getMatchNumber() != null ? m.getMatchNumber() : 0)
            .max()
            .orElse(0) + 1;
        int orderSeq = preservedGroupMatches.stream()
            .mapToInt(m -> m.getMatchOrder() != null ? m.getMatchOrder() : 0)
            .max()
            .orElse(0) + 1;
        int maxRotationUsed = rotations.size();

        List<List<List<Pairing>>> changedGroupRounds = new ArrayList<>(changedGroups.size());
        int maxRounds = 0;
        for (Group g : changedGroups) {
            List<CompetitionEntry> gEntries = requestedByGroupId.get(g.getGroupId()).stream()
                .map(assignedEntryMap::get)
                .toList();
            List<List<Pairing>> rounds = bergerRounds(g, gEntries);
            changedGroupRounds.add(rounds);
            maxRounds = Math.max(maxRounds, rounds.size());
        }

        for (int r = 0; r < maxRounds; r++) {
            for (int gIdx = 0; gIdx < changedGroups.size(); gIdx++) {
                List<List<Pairing>> gRds = changedGroupRounds.get(gIdx);
                if (r >= gRds.size()) continue;
                for (Pairing p : gRds.get(r)) {
                    int rotIdx = assignRotation(rotations, tableCount, p.sideA.getEntryId(), p.sideB.getEntryId());
                    int rotationNo = rotIdx + 1;
                    int courtNo = rotations.get(rotIdx).nextFreeCourt();
                    maxRotationUsed = Math.max(maxRotationUsed, rotationNo);

                    Match m = new Match();
                    m.setCompetitionId(competitionId);
                    m.setGroupId(p.group.getGroupId());
                    m.setStage("GROUP");
                    m.setMatchCode(String.format("L-%02d", lSeq));
                    m.setRoundLabel(p.group.getGroupName() + " " + (r + 1) + "R");
                    m.setMatchRound(r + 1);
                    m.setMatchNumber(lSeq);
                    m.setMatchOrder(orderSeq++);
                    m.setRotation(rotationNo);
                    m.setCourtNumber(courtNo);
                    m.setBestOf(bestOf);
                    m.setSideAEntryId(p.sideA.getEntryId());
                    m.setSideBEntryId(p.sideB.getEntryId());
                    m.setStatus(Status.SCHEDULED);
                    m.setSideASets(0);
                    m.setSideBSets(0);
                    m.setTotalSets(0);
                    m.setIsBye("N");
                    matchRepository.save(m);
                    lSeq++;
                }
            }
        }
        matchRepository.flush();

        if (!knockoutMatches.isEmpty()) {
            int minKnockoutRotation = knockoutMatches.stream()
                .map(Match::getRotation)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .min()
                .orElse(maxRotationUsed + 1);
            int rotationShift = minKnockoutRotation <= maxRotationUsed
                ? (maxRotationUsed + 1 - minKnockoutRotation)
                : 0;
            for (Match km : knockoutMatches) {
                km.setSideAEntryId(null);
                km.setSideBEntryId(null);
                km.setIsBye("N");
                km.setStatus(Status.SCHEDULED);
                km.setWinnerSide(null);
                km.setCompletedAt(null);
                km.setEndedAt(null);
                if (rotationShift > 0 && km.getRotation() != null) {
                    km.setRotation(km.getRotation() + rotationShift);
                }
            }
            matchRepository.flush();
        }

        if (c.getStatus() == Status.COMPLETED) {
            c.setStatus(Status.IN_PROGRESS);
            competitionRepository.saveAndFlush(c);
        }

        return getDraw(competitionId);
    }

    @Transactional
    public void resetDraw(int competitionId, boolean force) {
        Competition c = competitionGuard.lock(competitionId);
        List<Match> existingMatches = matchRepository.findAll(Queries.eq("competitionId", competitionId));
        List<Group> existingGroups = groupRepository.findAll(Queries.eq("competitionId", competitionId));
        if (hasGroupMatchRecords(existingMatches)) {
            throw new ApiException(ErrorCode.CONFLICT,
                "예선 경기 기록이 존재하여 대진표를 초기화할 수 없습니다.");
        }
        boolean hasCompleted = existingMatches.stream().anyMatch(this::isCompletedRealMatch);
        if (hasCompleted && !force) {
            throw new ApiException(ErrorCode.CONFLICT,
                "이미 완료된 경기가 있습니다. 강제 초기화하려면 force=true로 요청하세요.");
        }
        List<CompetitionEntry> allEntries = entryRepository.findByCompetitionIdOrderByEntryNoAscEntryIdAsc(competitionId);
        wipeDrawInternal(c, allEntries, existingGroups, existingMatches);
        c.setDrawFormat(null);
        c.setDrawGroupCount(null);
        c.setDrawQualifyPerGroup(null);
        c.setDrawBestOf(null);
        c.setDrawTableCount(null);
        c.setDrawSpreadSameClub(null);
        c.setDrawPlayAllSets(false);
        c.setStatus(Status.SCHEDULED);
        competitionRepository.saveAndFlush(c);
    }

    private void wipeDrawInternal(
        Competition c,
        List<CompetitionEntry> entries,
        List<Group> existingGroups,
        List<Match> existingMatches
    ) {
        for (CompetitionEntry e : entries) {
            e.setGroupId(null);
            e.setGroupOrder(null);
            e.setGroupRank(null);
        }
        entryRepository.flush();

        for (Match m : existingMatches) {
            m.setNextMatchId(null);
            m.setNextMatchSlot(null);
            m.setGroupId(null);
            setScoreRepository.deleteAll(setScoreRepository.findAll(Queries.eq("matchId", m.getMatchId())));
        }
        setScoreRepository.flush();
        matchRepository.flush();
        matchRepository.deleteAll(existingMatches);
        matchRepository.flush();

        groupRepository.deleteAll(existingGroups);
        groupRepository.flush();

        // Remove AUTO-formed team entries and their member links, preserving MANUAL entries
        List<CompetitionEntry> autoEntries = entries.stream()
            .filter(e -> CompetitionEntry.GEN_AUTO.equals(e.getTeamGenerationType()))
            .toList();
        if (!autoEntries.isEmpty()) {
            List<Long> autoIds = autoEntries.stream().map(CompetitionEntry::getEntryId).toList();
            entryMemberRepository.deleteByEntryIdIn(autoIds);
            entryMemberRepository.flush();
            entryRepository.deleteAll(autoEntries);
            entryRepository.flush();
        }
    }

    public record PlayerSeed(
        long entryId,
        int entryNo,
        long memberId,
        String name,
        int skillRank,
        String clubName,
        String eligibilityStatus,
        String eligibilityMessage
    ) {}

    /**
     * Split n attended individual players into teams of 4~5 players (at least 2 teams).
     * Prefers 5-member teams to minimize total team count: k = ceil(n / 5), valid iff k >= 2 and 4*k <= n.
     */
    public static Optional<List<Integer>> computeAutoTeamSizes(int n) {
        if (n < 8) return Optional.empty();
        int teamCount = (n + 4) / 5;
        if (teamCount < 2 || 4 * teamCount > n) return Optional.empty();
        int fiveCount = n - 4 * teamCount;
        int fourCount = teamCount - fiveCount;
        List<Integer> sizes = new ArrayList<>(teamCount);
        for (int i = 0; i < fiveCount; i++) sizes.add(5);
        for (int i = 0; i < fourCount; i++) sizes.add(4);
        return Optional.of(sizes);
    }

    /**
     * Snake-draft players sorted by skillRank (division numeric ascending) while minimizing same-club overlap per team.
     */
    public static List<List<PlayerSeed>> assignAutoTeams(List<PlayerSeed> players, List<Integer> teamSizes) {
        int teamCount = teamSizes.size();
        List<PlayerSeed> sorted = new ArrayList<>(players);
        sorted.sort(
            Comparator.comparingInt(PlayerSeed::skillRank)
                .thenComparing(p -> p.clubName() == null ? "\uFFFF" : p.clubName())
                .thenComparingInt(PlayerSeed::entryNo)
                .thenComparingLong(PlayerSeed::memberId)
        );

        List<List<PlayerSeed>> teams = new ArrayList<>(teamCount);
        List<Map<String, Integer>> teamClubCounts = new ArrayList<>(teamCount);
        for (int i = 0; i < teamCount; i++) {
            teams.add(new ArrayList<>(teamSizes.get(i)));
            teamClubCounts.add(new HashMap<>());
        }

        int idx = 0;
        int round = 0;
        while (idx < sorted.size()) {
            List<Integer> eligible = new ArrayList<>(teamCount);
            for (int t = 0; t < teamCount; t++) {
                if (teams.get(t).size() < teamSizes.get(t)) {
                    eligible.add(t);
                }
            }
            if (round % 2 == 1) {
                Collections.reverse(eligible);
            }
            int batchSize = Math.min(eligible.size(), sorted.size() - idx);
            Set<Integer> usedInRound = new HashSet<>();
            for (int b = 0; b < batchSize; b++) {
                PlayerSeed p = sorted.get(idx + b);
                String club = (p.clubName() != null && !p.clubName().isBlank()) ? p.clubName().trim() : null;
                int bestTeam = -1;
                int bestOverlap = Integer.MAX_VALUE;
                for (int t : eligible) {
                    if (usedInRound.contains(t)) continue;
                    int overlap = (club == null) ? 0 : teamClubCounts.get(t).getOrDefault(club, 0);
                    if (overlap < bestOverlap) {
                        bestOverlap = overlap;
                        bestTeam = t;
                        if (overlap == 0) break;
                    }
                }
                teams.get(bestTeam).add(p);
                usedInRound.add(bestTeam);
                if (club != null) {
                    teamClubCounts.get(bestTeam).merge(club, 1, Integer::sum);
                }
            }
            idx += batchSize;
            round++;
        }
        return teams;
    }

    private List<List<PlayerSeed>> planTeamsForIndividualMode(
        Competition c,
        List<CompetitionEntry> attendedIndividuals,
        List<List<Long>> manualTeamsReq
    ) {
        String regionScope = entryService.resolveRegionScope(c);
        List<Long> entryIds = attendedIndividuals.stream().map(CompetitionEntry::getEntryId).toList();
        List<CompetitionEntryMember> links = entryIds.isEmpty()
            ? List.of()
            : entryMemberRepository.findByEntryIdInOrderByEntryIdAscMemberOrderAsc(entryIds);
        Set<Long> memberIds = links.stream().map(CompetitionEntryMember::getMemberId).collect(Collectors.toSet());
        Map<Long, Member> memberMap = memberIds.isEmpty()
            ? Map.of()
            : memberRepository.findAllById(memberIds).stream().collect(Collectors.toMap(Member::getMemberId, m -> m));
        Map<Long, Long> entryToMemberId = new HashMap<>();
        for (CompetitionEntryMember link : links) {
            entryToMemberId.putIfAbsent(link.getEntryId(), link.getMemberId());
        }

        List<PlayerSeed> seeds = new ArrayList<>(attendedIndividuals.size());
        Map<Long, PlayerSeed> seedByMemberId = new LinkedHashMap<>();
        for (CompetitionEntry e : attendedIndividuals) {
            Long mid = entryToMemberId.get(e.getEntryId());
            if (mid == null) continue;
            Member m = memberMap.get(mid);
            if (m == null) continue;
            String effDiv = CompetitionEntryService.effectiveDivision(m, regionScope);
            Integer divNum = CompetitionEntryService.divisionNumeric(effDiv);
            int skillRank = divNum != null ? divNum : 999;
            PlayerSeed seed = new PlayerSeed(
                e.getEntryId(),
                e.getEntryNo(),
                m.getMemberId(),
                m.getName(),
                skillRank,
                m.getClubName(),
                e.getEligibilityStatus(),
                e.getEligibilityMessage()
            );
            seeds.add(seed);
            seedByMemberId.put(m.getMemberId(), seed);
        }

        if (manualTeamsReq != null) {
            if (manualTeamsReq.size() < 2) {
                throw new ApiException(ErrorCode.UNPROCESSABLE_ENTITY,
                    "수동 팀 편성은 최소 2팀 이상이어야 대진표를 생성할 수 있습니다.");
            }
            Set<Long> assignedMembers = new HashSet<>();
            List<List<PlayerSeed>> result = new ArrayList<>(manualTeamsReq.size());
            for (int i = 0; i < manualTeamsReq.size(); i++) {
                List<Long> teamMemberIds = manualTeamsReq.get(i);
                if (teamMemberIds == null || teamMemberIds.size() < 2) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR,
                        (i + 1) + "팀은 최소 2명 이상의 선수를 포함해야 합니다.");
                }
                List<PlayerSeed> teamSeeds = new ArrayList<>(teamMemberIds.size());
                for (Long mid : teamMemberIds) {
                    if (!assignedMembers.add(mid)) {
                        throw new ApiException(ErrorCode.CONFLICT,
                            "동일 선수가 여러 팀에 중복 배정되었습니다: memberId=" + mid);
                    }
                    PlayerSeed seed = seedByMemberId.get(mid);
                    if (seed == null) {
                        throw new ApiException(ErrorCode.UNPROCESSABLE_ENTITY,
                            "출석 확인(attended=true)된 개인 선등록 참가자만 수동 팀에 배정할 수 있습니다: memberId=" + mid);
                    }
                    teamSeeds.add(seed);
                }
                result.add(teamSeeds);
            }
            return result;
        }

        Optional<List<Integer>> sizesOpt = computeAutoTeamSizes(seeds.size());
        if (sizesOpt.isEmpty()) {
            throw new ApiException(ErrorCode.UNPROCESSABLE_ENTITY,
                "출석 인원(" + seeds.size() + "명)은 4~5명 단위(최소 2팀)로 자동 팀 편성이 불가능합니다. "
                    + "manualTeams로 수동 팀을 지정해 대진표를 생성해 주세요.");
        }
        return assignAutoTeams(seeds, sizesOpt.get());
    }

    private List<CompetitionEntry> persistAutoFormedTeams(int competitionId, List<List<PlayerSeed>> plannedTeams) {
        int nextEntryNo = ((Number) em.createNativeQuery(
            "select coalesce(max(entry_no), 0) + 1 from competition_entry where competition_id = :cid")
            .setParameter("cid", competitionId)
            .getSingleResult()).intValue();

        String batchId = UUID.randomUUID().toString();
        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        List<CompetitionEntry> created = new ArrayList<>(plannedTeams.size());

        for (int i = 0; i < plannedTeams.size(); i++) {
            List<PlayerSeed> team = plannedTeams.get(i);
            List<String> warningMsgs = team.stream()
                .filter(p -> "WARNING".equals(p.eligibilityStatus()))
                .map(p -> p.eligibilityMessage() != null ? p.eligibilityMessage() : (p.name() + " 자격 확인 필요"))
                .toList();

            CompetitionEntry entry = new CompetitionEntry();
            entry.setCompetitionId(competitionId);
            entry.setEntryNo(nextEntryNo++);
            entry.setEntryKind(CompetitionEntry.KIND_TEAM);
            entry.setTeamGenerationType(CompetitionEntry.GEN_AUTO);
            entry.setAutoBatchId(batchId);
            entry.setTeamNo(i + 1);
            entry.setEligibilityStatus(warningMsgs.isEmpty() ? "CONFIRMED" : "WARNING");
            if (!warningMsgs.isEmpty()) {
                String combined = String.join("; ", warningMsgs);
                entry.setEligibilityMessage(combined.length() > 300 ? combined.substring(0, 300) : combined);
            }
            entry.setAttended(true);
            entry.setCreatedAt(now);
            entry.setUpdatedAt(now);
            entryRepository.saveAndFlush(entry);

            for (int mIdx = 0; mIdx < team.size(); mIdx++) {
                CompetitionEntryMember link = new CompetitionEntryMember();
                link.setEntryId(entry.getEntryId());
                link.setMemberId(team.get(mIdx).memberId());
                link.setMemberOrder(mIdx + 1);
                entryMemberRepository.save(link);
            }
            created.add(entry);
        }
        entryMemberRepository.flush();
        return created;
    }

    private void createKnockoutShell(
        int competitionId,
        int entrantCount,
        int bestOf,
        int tableCount,
        int startRotationOffset,
        int startOrderSeq,
        List<CompetitionEntry> directEntrants
    ) {
        int size = 2;
        while (size < entrantCount) size *= 2;

        List<List<Match>> rounds = new ArrayList<>();
        int tSeq = 1;
        int orderSeq = startOrderSeq;
        int currentRotation = startRotationOffset;

        for (int matchCnt = size / 2, round = 1; matchCnt >= 1; matchCnt /= 2, round++) {
            int roundWidth = matchCnt * 2;
            String rLabel = knockoutRoundLabel(roundWidth);
            List<Match> roundMatches = new ArrayList<>(matchCnt);
            int courtInRot = 0;
            currentRotation++;

            for (int i = 0; i < matchCnt; i++) {
                if (courtInRot >= tableCount) {
                    currentRotation++;
                    courtInRot = 0;
                }
                courtInRot++;
                Match m = new Match();
                m.setCompetitionId(competitionId);
                m.setStage("KNOCKOUT");
                m.setMatchCode(String.format("T-%02d", tSeq++));
                m.setRoundLabel(rLabel);
                m.setMatchRound(round);
                m.setMatchNumber(i + 1);
                m.setMatchOrder(orderSeq++);
                m.setRotation(currentRotation);
                m.setCourtNumber(courtInRot);
                m.setBestOf(bestOf);
                m.setStatus(Status.SCHEDULED);
                m.setSideASets(0);
                m.setSideBSets(0);
                m.setTotalSets(0);
                m.setIsBye("N");
                matchRepository.saveAndFlush(m);
                roundMatches.add(m);
            }
            rounds.add(roundMatches);
        }

        for (int r = 0; r < rounds.size() - 1; r++) {
            List<Match> cur = rounds.get(r);
            List<Match> nxt = rounds.get(r + 1);
            for (int i = 0; i < cur.size(); i++) {
                Match m = cur.get(i);
                m.setNextMatchId(nxt.get(i / 2).getMatchId());
                m.setNextMatchSlot(i % 2 == 0 ? Side.SIDE_A : Side.SIDE_B);
            }
        }
        matchRepository.flush();

        if (!directEntrants.isEmpty()) {
            seedKnockoutRoundOne(rounds.get(0), size, directEntrants.stream().map(CompetitionEntry::getEntryId).toList());
        }
    }

    public void seedKnockoutRoundOne(List<Match> roundOneMatches, int bracketSize, List<Long> orderedSeedEntryIds) {
        List<Integer> seedPositions = bracketSeedOrder(bracketSize);
        for (int i = 0; i < bracketSize; i++) {
            int seed = seedPositions.get(i);
            Match m = roundOneMatches.get(i / 2);
            if (seed > orderedSeedEntryIds.size()) {
                m.setIsBye("Y");
            } else {
                Long entryId = orderedSeedEntryIds.get(seed - 1);
                if (i % 2 == 0) m.setSideAEntryId(entryId);
                else m.setSideBEntryId(entryId);
            }
        }
        matchRepository.flush();

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        for (Match m : roundOneMatches) {
            if ("Y".equals(m.getIsBye())) {
                if (m.getSideAEntryId() != null && m.getSideBEntryId() == null) {
                    m.setWinnerSide(WinnerSide.SIDE_A);
                    m.setStatus(Status.COMPLETED);
                    m.setCompletedAt(now);
                    m.setEndedAt(now);
                    advanceEntryWinner(m, m.getSideAEntryId());
                } else if (m.getSideBEntryId() != null && m.getSideAEntryId() == null) {
                    m.setWinnerSide(WinnerSide.SIDE_B);
                    m.setStatus(Status.COMPLETED);
                    m.setCompletedAt(now);
                    m.setEndedAt(now);
                    advanceEntryWinner(m, m.getSideBEntryId());
                }
            }
        }
        matchRepository.flush();
    }

    public void advanceEntryWinner(Match source, Long winningEntryId) {
        if (winningEntryId == null || source.getNextMatchId() == null || source.getNextMatchSlot() == null) {
            return;
        }
        Match next = matchRepository.findById(source.getNextMatchId()).orElse(null);
        if (next == null) return;
        if (next.getStatus() != Status.SCHEDULED && !"Y".equals(next.getIsBye())) {
            throw new ApiException(ErrorCode.CONFLICT, "이미 다음 라운드 경기가 진행되었거나 완료되어 결과를 변경할 수 없습니다.");
        }
        if (source.getNextMatchSlot() == Side.SIDE_A) {
            next.setSideAEntryId(winningEntryId);
        } else {
            next.setSideBEntryId(winningEntryId);
        }
        matchRepository.saveAndFlush(next);
    }

    public static List<Integer> bracketSeedOrder(int size) {
        List<Integer> seeds = new ArrayList<>(List.of(1, 2));
        for (int width = 4; width <= size; width *= 2) {
            List<Integer> expanded = new ArrayList<>(width);
            for (int seed : seeds) {
                expanded.add(seed);
                expanded.add(width + 1 - seed);
            }
            seeds = expanded;
        }
        return seeds;
    }

    private static String knockoutRoundLabel(int roundWidth) {
        if (roundWidth == 2) return "결승";
        if (roundWidth == 4) return "4강";
        if (roundWidth == 8) return "8강";
        return roundWidth + "강";
    }

    private static String groupLabel(int index) {
        if (index < 26) {
            return ((char) ('A' + index)) + "조";
        }
        return (index + 1) + "조";
    }

    private void rebalanceBuckets(List<List<CompetitionEntry>> buckets) {
        while (true) {
            int maxIdx = 0, minIdx = 0;
            for (int i = 1; i < buckets.size(); i++) {
                if (buckets.get(i).size() > buckets.get(maxIdx).size()) maxIdx = i;
                if (buckets.get(i).size() < buckets.get(minIdx).size()) minIdx = i;
            }
            if (buckets.get(maxIdx).size() - buckets.get(minIdx).size() <= 1) break;
            List<CompetitionEntry> from = buckets.get(maxIdx);
            buckets.get(minIdx).add(from.remove(from.size() - 1));
        }
    }

    private record Pairing(Group group, CompetitionEntry sideA, CompetitionEntry sideB) {}

    private List<List<Pairing>> bergerRounds(Group group, List<CompetitionEntry> entries) {
        int n = entries.size();
        if (n < 2) return List.of();
        List<CompetitionEntry> slots = new ArrayList<>(entries);
        if (n % 2 != 0) {
            slots.add(null);
        }
        int m = slots.size();
        int totalRounds = m - 1;
        List<List<Pairing>> rounds = new ArrayList<>(totalRounds);
        for (int r = 0; r < totalRounds; r++) {
            List<Pairing> roundPairs = new ArrayList<>();
            for (int k = 0; k < m / 2; k++) {
                CompetitionEntry a = slots.get(k);
                CompetitionEntry b = slots.get(m - 1 - k);
                if (a != null && b != null) {
                    roundPairs.add(new Pairing(group, a, b));
                }
            }
            rounds.add(roundPairs);
            CompetitionEntry last = slots.remove(m - 1);
            slots.add(1, last);
        }
        return rounds;
    }

    private static class RotationSlot {
        int count = 0;
        final Set<Long> busyEntries = new HashSet<>();
        final Set<Integer> usedCourts = new HashSet<>();

        int nextFreeCourt() {
            int c = 1;
            while (usedCourts.contains(c)) c++;
            usedCourts.add(c);
            return c;
        }
    }

    private int assignRotation(List<RotationSlot> rotations, int tableCount, long entryA, long entryB) {
        for (int i = 0; i < rotations.size(); i++) {
            RotationSlot slot = rotations.get(i);
            if (slot.count < tableCount && !slot.busyEntries.contains(entryA) && !slot.busyEntries.contains(entryB)) {
                slot.count++;
                slot.busyEntries.add(entryA);
                slot.busyEntries.add(entryB);
                return i;
            }
        }
        RotationSlot fresh = new RotationSlot();
        fresh.count = 1;
        fresh.busyEntries.add(entryA);
        fresh.busyEntries.add(entryB);
        rotations.add(fresh);
        return rotations.size() - 1;
    }
}
