package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MatchAdvancementService {
    private final MatchRepository matches;
    private final MatchParticipantRepository players;
    private final CompetitionGuard guard;
    private final EntityManager em;

    public boolean finished(Match m) {
        return m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER;
    }

    public List<MatchParticipant> lineup(int id) {
        return players.findAll(Queries.eq("matchId", id),
            org.springframework.data.domain.Sort.by("side", "participantOrder"));
    }

    public void checkResultChange(Match m, WinnerSide previous) {
        if (previous != null && previous != m.getWinnerSide() && m.getNextMatchId() != null && m.getNextMatchSlot() != null) {
            Match next = matches.findById(m.getNextMatchId()).orElse(null);
            if (next == null) return;
            var occupied = lineup(next.getMatchId()).stream()
                .filter(p -> p.getSide() == m.getNextMatchSlot()).toList();
            if (occupied.isEmpty()) return;
            if (next.getStatus() != Status.SCHEDULED && !"Y".equals(next.getIsBye())) {
                throw new ApiException(ErrorCode.CONFLICT,
                    "A winner has already advanced and the downstream match has started or completed.");
            }
            // Clear the occupied slot in the downstream match so the updated winner can advance
            guard.match(next);
            em.refresh(next, LockModeType.PESSIMISTIC_WRITE);
            players.deleteAll(occupied);
            players.flush();
            if ("Y".equals(next.getIsBye())) {
                WinnerSide prevNextWinner = next.getWinnerSide();
                next.setWinnerSide(null);
                next.setStatus(Status.SCHEDULED);
                next.setCompletedAt(null);
                next.setEndedAt(null);
                matches.flush();
                checkResultChange(next, prevNextWinner);
            }
        }
    }

    @Transactional
    public void advance(Match source) {
        Set<Integer> visited = new HashSet<>();
        Match current = source;
        while (finished(current) && current.getNextMatchId() != null && current.getNextMatchSlot() != null) {
            if (!visited.add(current.getMatchId())) throw new ApiException(ErrorCode.CONFLICT, "Bracket cycle detected.");
            if (current.getWinnerSide() == null || current.getWinnerSide() == WinnerSide.DRAW)
                throw new ApiException(ErrorCode.CONFLICT, "An advancing match must have a winner.");
            Match next = matches.findById(current.getNextMatchId()).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
            if (!Objects.equals(current.getCompetitionId(), next.getCompetitionId()))
                throw new ApiException(ErrorCode.CONFLICT, "Invalid bracket destination.");
            guard.match(next);
            em.refresh(next, LockModeType.PESSIMISTIC_WRITE);
            Side slot = current.getNextMatchSlot();
            WinnerSide winner = current.getWinnerSide();
            var winners = lineup(current.getMatchId()).stream().filter(p -> p.getSide().name().equals(winner.name())).toList();
            if (winners.isEmpty()) throw new ApiException(ErrorCode.CONFLICT, "Winning side has no participants.");
            var existing = lineup(next.getMatchId());
            var occupied = existing.stream().filter(p -> p.getSide() == slot).toList();
            if (!occupied.isEmpty()) {
                if (!occupied.stream().map(MatchParticipant::getUserId).toList()
                    .equals(winners.stream().map(MatchParticipant::getUserId).toList()))
                    org.slf4j.LoggerFactory.getLogger(getClass()).warn(
                        "Bracket slot already assigned: source={} destination={} slot={}; preserving participants",
                        current.getMatchId(), next.getMatchId(), slot);
                return;
            }
            if (next.getStatus() != Status.SCHEDULED) throw new ApiException(ErrorCode.CONFLICT, "Next match has already started.");
            for (var p : winners) {
                if (existing.stream().anyMatch(e -> e.getUserId().equals(p.getUserId())))
                    throw new ApiException(ErrorCode.CONFLICT, "Winner already occupies the opposite side.");
                addPlayer(next.getMatchId(), p.getUserId(), slot, p.getParticipantOrder());
            }
            players.flush();
            if (!"Y".equals(next.getIsBye())) return;
            completeBye(next);
            current = next;
        }
    }

    public void addPlayer(int matchId, int userId, Side side, int order) {
        MatchParticipant p = new MatchParticipant();
        p.setMatchId(matchId);
        p.setUserId(userId);
        p.setSide(side);
        p.setParticipantOrder(order);
        p.setCreatDate(LocalDate.now(ZoneId.of("Asia/Seoul")));
        p.setUpDate(p.getCreatDate());
        players.save(p);
    }

    public void completeBye(Match m) {
        var lineup = lineup(m.getMatchId());
        if (lineup.isEmpty() || lineup.stream().map(MatchParticipant::getSide).distinct().count() != 1)
            throw new ApiException(ErrorCode.CONFLICT, "A bye requires exactly one participating side.");
        Side side = lineup.get(0).getSide();
        boolean waiting = matches.findAll(Queries.eq("nextMatchId", m.getMatchId())).stream()
            .anyMatch(in -> in.getNextMatchSlot() != side && !finished(in));
        if (waiting) throw new ApiException(ErrorCode.CONFLICT, "Cannot award a bye while an opposing feeder is pending.");
        OffsetDateTime now = OffsetDateTime.now(ZoneId.of("Asia/Seoul"));
        m.setWinnerSide(WinnerSide.valueOf(side.name()));
        m.setStatus(Status.COMPLETED);
        m.setCompletedAt(now);
        m.setEndedAt(now);
    }
}
