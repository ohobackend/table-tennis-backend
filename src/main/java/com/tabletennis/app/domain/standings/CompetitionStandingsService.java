package com.tabletennis.app.domain.standings;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.common.util.WinnerSide;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.setscore.SetScore;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.standings.dto.StandingsResponse;
import com.tabletennis.app.domain.standings.dto.StandingsResponse.GroupStanding;
import com.tabletennis.app.domain.standings.dto.StandingsResponse.StandingRow;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompetitionStandingsService {
    private final CompetitionRepository competitionRepository;
    private final GroupRepository groupRepository;
    private final CompetitionEntryRepository entryRepository;
    private final CompetitionEntryService entryService;
    private final MatchRepository matchRepository;
    private final SetScoreRepository setScoreRepository;

    private boolean isFinished(Match m) {
        return m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER;
    }

    public StandingsResponse standings(int competitionId) {
        if (!competitionRepository.existsById(competitionId)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "종목을 찾을 수 없습니다.");
        }
        List<Group> groups = groupRepository.findAll(
            Queries.eq("competitionId", competitionId),
            Sort.by(Sort.Direction.ASC, "groupId")
        );
        List<GroupStanding> result = new ArrayList<>(groups.size());
        for (Group g : groups) {
            result.add(computeGroupStanding(g));
        }
        return new StandingsResponse(result);
    }

    public GroupStanding computeGroupStanding(Group g) {
        List<CompetitionEntry> entries = entryRepository.findByGroupIdOrderByGroupOrderAscEntryNoAsc(g.getGroupId());
        if (entries.isEmpty()) {
            return new GroupStanding(g.getGroupId(), g.getGroupName(), "Y".equals(g.getIsFinalized()), false, List.of());
        }

        Map<Long, String> displayNames = entryService.displayNamesById(
            entries.stream().map(CompetitionEntry::getEntryId).toList()
        );

        List<Match> allGroupMatches = matchRepository.findAll(Queries.eq("groupId", g.getGroupId())).stream()
            .filter(m -> m.getStatus() != Status.CANCELLED)
            .toList();
        List<Match> completedMatches = allGroupMatches.stream()
            .filter(this::isFinished)
            .filter(m -> m.getSideAEntryId() != null && m.getSideBEntryId() != null)
            .toList();
        boolean allGroupMatchesCompleted = !allGroupMatches.isEmpty() && allGroupMatches.stream().allMatch(this::isFinished);

        Map<Integer, List<SetScore>> setsByMatch = new HashMap<>();
        for (Match m : completedMatches) {
            setsByMatch.put(m.getMatchId(), setScoreRepository.findAll(Queries.eq("matchId", m.getMatchId())));
        }

        Map<Long, EntryStats> statsMap = new LinkedHashMap<>();
        for (CompetitionEntry e : entries) {
            statsMap.put(e.getEntryId(), new EntryStats(e.getEntryId(), displayNames.getOrDefault(e.getEntryId(), "Entry#" + e.getEntryNo()), e.getGroupRank()));
        }

        for (Match m : completedMatches) {
            EntryStats a = statsMap.get(m.getSideAEntryId());
            EntryStats b = statsMap.get(m.getSideBEntryId());
            if (a == null || b == null) continue;

            int aSets = Objects.requireNonNullElse(m.getSideASets(), 0);
            int bSets = Objects.requireNonNullElse(m.getSideBSets(), 0);
            a.played++;
            b.played++;
            if (m.getWinnerSide() == WinnerSide.SIDE_A) {
                a.wins++;
                b.losses++;
            } else if (m.getWinnerSide() == WinnerSide.SIDE_B) {
                b.wins++;
                a.losses++;
            } else if (m.getWinnerSide() == WinnerSide.DRAW) {
                a.draws++;
                b.draws++;
            }
            a.setsWon += aSets;
            a.setsLost += bSets;
            b.setsWon += bSets;
            b.setsLost += aSets;

            List<SetScore> mSets = setsByMatch.getOrDefault(m.getMatchId(), List.of());
            if (!mSets.isEmpty()) {
                for (SetScore s : mSets) {
                    a.pointsWon += s.getSideAPoint();
                    a.pointsLost += s.getSideBPoint();
                    b.pointsWon += s.getSideBPoint();
                    b.pointsLost += s.getSideAPoint();
                }
            } else {
                a.missingSetPoints = true;
                b.missingSetPoints = true;
            }
        }

        boolean finalized = "Y".equals(g.getIsFinalized());

        // Group entries by league points (win=2, draw=1, loss=0) descending
        TreeMap<Integer, List<EntryStats>> byLeaguePoints = new TreeMap<>(Comparator.reverseOrder());
        for (EntryStats s : statsMap.values()) {
            byLeaguePoints.computeIfAbsent(s.wins * 2 + s.draws, k -> new ArrayList<>()).add(s);
        }

        List<RankedEntry> ranked = new ArrayList<>(entries.size());
        int currentRank = 1;
        boolean anyUnresolvedTie = false;

        for (List<EntryStats> bucket : byLeaguePoints.values()) {
            if (bucket.size() == 1) {
                EntryStats only = bucket.get(0);
                int r = (finalized && only.savedGroupRank != null) ? only.savedGroupRank : currentRank;
                ranked.add(new RankedEntry(only, r, false));
                currentRank++;
                continue;
            }

            Set<Long> bucketIds = bucket.stream().map(s -> s.entryId).collect(Collectors.toSet());
            List<Match> subMatches = completedMatches.stream()
                .filter(m -> bucketIds.contains(m.getSideAEntryId()) && bucketIds.contains(m.getSideBEntryId()))
                .toList();
            boolean allOverallHavePoints = bucket.stream().allMatch(s -> s.played > 0 && !s.missingSetPoints);

            if (subMatches.isEmpty()) {
                Comparator<EntryStats> provisionalCmp = (x, y) -> {
                    int wCmp = Integer.compare(y.wins, x.wins);
                    if (wCmp != 0) return wCmp;
                    int sr = compareRatio(x.setsWon, x.setsLost, y.setsWon, y.setsLost);
                    if (sr != 0) return -sr;
                    if (allOverallHavePoints) {
                        int pr = compareRatio(x.pointsWon, x.pointsLost, y.pointsWon, y.pointsLost);
                        if (pr != 0) return -pr;
                    }
                    return 0;
                };
                bucket.sort(provisionalCmp.thenComparingLong(s -> s.entryId));
                int bucketStartRank = currentRank;
                for (int i = 0; i < bucket.size(); i++) {
                    EntryStats cur = bucket.get(i);
                    if (i > 0 && provisionalCmp.compare(bucket.get(i - 1), cur) != 0) {
                        bucketStartRank = currentRank + i;
                    }
                    boolean tied = (i > 0 && provisionalCmp.compare(bucket.get(i - 1), cur) == 0)
                        || (i + 1 < bucket.size() && provisionalCmp.compare(cur, bucket.get(i + 1)) == 0);
                    if (tied && allGroupMatchesCompleted) anyUnresolvedTie = true;
                    int r = (finalized && cur.savedGroupRank != null) ? cur.savedGroupRank : bucketStartRank;
                    ranked.add(new RankedEntry(cur, r, tied));
                }
                currentRank += bucket.size();
            } else {
                Map<Long, SubStats> subMap = new HashMap<>();
                for (EntryStats s : bucket) subMap.put(s.entryId, new SubStats());
                boolean allSubHavePoints = true;
                for (Match m : subMatches) {
                    SubStats sa = subMap.get(m.getSideAEntryId());
                    SubStats sb = subMap.get(m.getSideBEntryId());
                    if (m.getWinnerSide() == WinnerSide.SIDE_A) sa.wins++;
                    else if (m.getWinnerSide() == WinnerSide.SIDE_B) sb.wins++;
                    else if (m.getWinnerSide() == WinnerSide.DRAW) {
                        sa.draws++;
                        sb.draws++;
                    }
                    int aSets = Objects.requireNonNullElse(m.getSideASets(), 0);
                    int bSets = Objects.requireNonNullElse(m.getSideBSets(), 0);
                    sa.setsWon += aSets;
                    sa.setsLost += bSets;
                    sb.setsWon += bSets;
                    sb.setsLost += aSets;
                    List<SetScore> mSets = setsByMatch.getOrDefault(m.getMatchId(), List.of());
                    if (mSets.isEmpty()) {
                        allSubHavePoints = false;
                    } else {
                        for (SetScore sc : mSets) {
                            sa.pointsWon += sc.getSideAPoint();
                            sa.pointsLost += sc.getSideBPoint();
                            sb.pointsWon += sc.getSideBPoint();
                            sb.pointsLost += sc.getSideAPoint();
                        }
                    }
                }
                final boolean useSubPoints = allSubHavePoints;
                Comparator<EntryStats> tieCmp = (x, y) -> {
                    SubStats sx = subMap.get(x.entryId);
                    SubStats sy = subMap.get(y.entryId);
                    int subPtsCmp = Integer.compare(sy.wins * 2 + sy.draws, sx.wins * 2 + sx.draws);
                    if (subPtsCmp != 0) return subPtsCmp;
                    int wCmp = Integer.compare(sy.wins, sx.wins);
                    if (wCmp != 0) return wCmp;
                    int sr = compareRatio(sx.setsWon, sx.setsLost, sy.setsWon, sy.setsLost);
                    if (sr != 0) return -sr;
                    if (useSubPoints) {
                        int pr = compareRatio(sx.pointsWon, sx.pointsLost, sy.pointsWon, sy.pointsLost);
                        if (pr != 0) return -pr;
                    }
                    // Fallback when head-to-head ended in draw (e.g. 4:4 in 3+ team group): overall set ratio & point ratio
                    int overallSr = compareRatio(x.setsWon, x.setsLost, y.setsWon, y.setsLost);
                    if (overallSr != 0) return -overallSr;
                    if (allOverallHavePoints) {
                        int overallPr = compareRatio(x.pointsWon, x.pointsLost, y.pointsWon, y.pointsLost);
                        if (overallPr != 0) return -overallPr;
                    }
                    return 0;
                };
                bucket.sort(tieCmp.thenComparingLong(s -> s.entryId));
                List<HeadToHeadTieBreakHelper.DirectMatch> directSubMatches = subMatches.stream()
                    .map(m -> new HeadToHeadTieBreakHelper.DirectMatch(m.getSideAEntryId(), m.getSideBEntryId(), m.getWinnerSide()))
                    .toList();
                var resolved = HeadToHeadTieBreakHelper.resolve(
                    bucket,
                    currentRank,
                    s -> s.entryId,
                    s -> new HeadToHeadTieBreakHelper.OverallRecord(s.wins, s.losses, s.draws, s.setsWon, s.setsLost),
                    directSubMatches,
                    tieCmp,
                    Comparator.comparingLong(s -> s.entryId)
                );
                int expectedSubMatchCount = (bucket.size() * (bucket.size() - 1)) / 2;
                boolean subComplete = subMatches.size() >= expectedSubMatchCount;
                for (var item : resolved) {
                    EntryStats cur = item.item();
                    if (item.tied() && (allGroupMatchesCompleted || subComplete)) {
                        anyUnresolvedTie = true;
                    }
                    int r = (finalized && cur.savedGroupRank != null) ? cur.savedGroupRank : item.rank();
                    ranked.add(new RankedEntry(cur, r, item.tied()));
                }
                currentRank += bucket.size();
            }
        }

        ranked.sort(Comparator.comparingInt((RankedEntry re) -> re.rank).thenComparingLong(re -> re.stats.entryId));

        List<StandingRow> rows = new ArrayList<>(ranked.size());
        for (RankedEntry re : ranked) {
            EntryStats s = re.stats;
            Double setRatio;
            String setRatioDisplay;
            if (s.setsLost == 0 && s.setsWon > 0) {
                setRatio = null;
                setRatioDisplay = "∞";
            } else if (s.setsLost == 0) {
                setRatio = 0.0;
                setRatioDisplay = "0.00";
            } else {
                double raw = (double) s.setsWon / s.setsLost;
                setRatio = Math.round(raw * 100.0) / 100.0;
                setRatioDisplay = String.format(Locale.ROOT, "%.2f", raw);
            }
            String rowStatus = (finalized || (allGroupMatchesCompleted && !re.tied)) ? "CONFIRMED" : "PROVISIONAL";
            rows.add(new StandingRow(
                re.rank,
                s.entryId,
                s.displayName,
                s.played,
                s.wins,
                s.draws,
                s.losses,
                s.setsWon,
                s.setsLost,
                setRatio,
                setRatioDisplay,
                rowStatus
            ));
        }

        return new GroupStanding(
            g.getGroupId(),
            g.getGroupName(),
            finalized,
            !finalized && anyUnresolvedTie,
            rows
        );
    }

    public static int compareRatio(int won1, int lost1, int won2, int lost2) {
        if (won1 == 0 && lost1 == 0 && won2 == 0 && lost2 == 0) return 0;
        if (lost1 == 0 && won1 > 0) {
            if (lost2 == 0 && won2 > 0) return Integer.compare(won1, won2);
            return 1;
        }
        if (lost2 == 0 && won2 > 0) {
            return -1;
        }
        if (lost1 == 0) {
            return won2 > 0 ? -1 : 0;
        }
        if (lost2 == 0) {
            return won1 > 0 ? 1 : 0;
        }
        return Long.compare((long) won1 * lost2, (long) won2 * lost1);
    }

    private static class EntryStats {
        final long entryId;
        final String displayName;
        final Integer savedGroupRank;
        int played;
        int wins;
        int draws;
        int losses;
        int draws;
        int setsWon;
        int setsLost;
        int pointsWon;
        int pointsLost;
        boolean missingSetPoints;

        EntryStats(long entryId, String displayName, Integer savedGroupRank) {
            this.entryId = entryId;
            this.displayName = displayName;
            this.savedGroupRank = savedGroupRank;
        }
    }

    private static class SubStats {
        int wins;
        int draws;
        int setsWon;
        int setsLost;
        int pointsWon;
        int pointsLost;
    }

    private record RankedEntry(EntryStats stats, int rank, boolean tied) {}
}
