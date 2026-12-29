package com.tabletennis.app.domain.standings;

import com.tabletennis.app.common.util.WinnerSide;
import java.util.*;
import java.util.function.Function;

/**
 * Resolves relative order and tie flags for a group of teams that already have
 * a base ranking order (e.g. mini-league tie-break).
 *
 * When consecutive teams share identical overall records (wins, losses, draws,
 * setsWon, setsLost, and setRatio), and all pairwise head-to-head matches among
 * those teams are finished (COMPLETED or WALKOVER), their direct head-to-head
 * win count takes precedence over the base tie-breaker.
 */
public final class HeadToHeadTieBreakHelper {
    private HeadToHeadTieBreakHelper() {}

    public record OverallRecord(int wins, int losses, int draws, int setsWon, int setsLost) {
        public boolean sameAs(OverallRecord other) {
            return wins == other.wins
                && losses == other.losses
                && draws == other.draws
                && setsWon == other.setsWon
                && setsLost == other.setsLost
                && CompetitionStandingsService.compareRatio(setsWon, setsLost, other.setsWon, other.setsLost) == 0;
        }
    }

    public record DirectMatch(long sideAId, long sideBId, WinnerSide winnerSide) {}

    public record ResolvedItem<T>(T item, int rank, boolean tied) {}

    private record OrderedEntry<T>(T item, int runIndex, boolean runResolved, Map<Long, Integer> directWins) {}

    public static <T> List<ResolvedItem<T>> resolve(
        List<T> sortedItems,
        int startRank,
        Function<T, Long> idExtractor,
        Function<T, OverallRecord> recordExtractor,
        List<DirectMatch> finishedMatches,
        Comparator<T> baseComparator,
        Comparator<T> deterministicTieBreaker
    ) {
        if (sortedItems.isEmpty()) {
            return List.of();
        }

        List<OrderedEntry<T>> ordered = new ArrayList<>(sortedItems.size());
        int runIndex = 0;
        int idx = 0;

        while (idx < sortedItems.size()) {
            OverallRecord baseRec = recordExtractor.apply(sortedItems.get(idx));
            int end = idx + 1;
            while (end < sortedItems.size() && baseRec.sameAs(recordExtractor.apply(sortedItems.get(end)))) {
                end++;
            }

            List<T> runItems = new ArrayList<>(sortedItems.subList(idx, end));
            boolean runResolved = false;
            Map<Long, Integer> directWins = Map.of();

            if (runItems.size() >= 2 && finishedMatches != null && !finishedMatches.isEmpty()) {
                Set<Long> runIds = new HashSet<>(runItems.size());
                for (T item : runItems) {
                    runIds.add(idExtractor.apply(item));
                }

                List<DirectMatch> runMatches = new ArrayList<>();
                Set<String> playedPairs = new HashSet<>();
                for (DirectMatch m : finishedMatches) {
                    if (m.sideAId() != m.sideBId() && runIds.contains(m.sideAId()) && runIds.contains(m.sideBId())) {
                        runMatches.add(m);
                        long minId = Math.min(m.sideAId(), m.sideBId());
                        long maxId = Math.max(m.sideAId(), m.sideBId());
                        playedPairs.add(minId + ":" + maxId);
                    }
                }

                long expectedPairs = (long) runItems.size() * (runItems.size() - 1) / 2;
                if (playedPairs.size() >= expectedPairs) {
                    Map<Long, Integer> winsMap = new HashMap<>();
                    for (Long id : runIds) {
                        winsMap.put(id, 0);
                    }
                    for (DirectMatch m : runMatches) {
                        if (m.winnerSide() == WinnerSide.SIDE_A) {
                            winsMap.merge(m.sideAId(), 1, Integer::sum);
                        } else if (m.winnerSide() == WinnerSide.SIDE_B) {
                            winsMap.merge(m.sideBId(), 1, Integer::sum);
                        }
                    }

                    Comparator<T> runCmp = Comparator
                        .<T>comparingInt(x -> winsMap.getOrDefault(idExtractor.apply(x), 0))
                        .reversed()
                        .thenComparing(baseComparator);
                    runItems.sort(runCmp.thenComparing(deterministicTieBreaker));
                    runResolved = true;
                    directWins = winsMap;
                }
            }

            for (T item : runItems) {
                ordered.add(new OrderedEntry<>(item, runIndex, runResolved, directWins));
            }
            runIndex++;
            idx = end;
        }

        int n = ordered.size();
        boolean[] tiedWithPrev = new boolean[n];
        for (int i = 1; i < n; i++) {
            OrderedEntry<T> prev = ordered.get(i - 1);
            OrderedEntry<T> cur = ordered.get(i);
            if (prev.runIndex() == cur.runIndex() && cur.runResolved()) {
                int prevWins = cur.directWins().getOrDefault(idExtractor.apply(prev.item()), 0);
                int curWins = cur.directWins().getOrDefault(idExtractor.apply(cur.item()), 0);
                tiedWithPrev[i] = (prevWins == curWins) && (baseComparator.compare(prev.item(), cur.item()) == 0);
            } else {
                tiedWithPrev[i] = (baseComparator.compare(prev.item(), cur.item()) == 0);
            }
        }

        List<ResolvedItem<T>> result = new ArrayList<>(n);
        int currentRank = startRank;
        for (int i = 0; i < n; i++) {
            if (i > 0 && !tiedWithPrev[i]) {
                currentRank = startRank + i;
            }
            boolean tied = (i > 0 && tiedWithPrev[i]) || (i + 1 < n && tiedWithPrev[i + 1]);
            result.add(new ResolvedItem<>(ordered.get(i).item(), currentRank, tied));
        }
        return result;
    }
}
