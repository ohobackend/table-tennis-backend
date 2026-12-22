package com.tabletennis.app.domain.audit;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.tournament.TournamentId;
import com.tabletennis.app.domain.tournament.TournamentRepository;
import com.tabletennis.app.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditLogService {
    private final AuditLogRepository repository;
    private final TournamentRepository tournaments;
    private final UserRepository users;

    public record AuditLogResponse(
        Long id,
        OffsetDateTime createdAt,
        String actorName,
        String action,
        String target,
        String beforeValue,
        String afterValue,
        String reason
    ) {}

    public ApiResponse<List<AuditLogResponse>> list(int year, int id, int page, int size) {
        if (!tournaments.existsById(new TournamentId(year, id))) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        var result = repository.findByTournamentYearAndTournamentIdOrderByCreatedAtDescIdDesc(
            year, id, PageRequest.of(safePage - 1, safeSize));
        var content = result.map(a -> new AuditLogResponse(
            a.getId(), a.getCreatedAt(), a.getActorName(), a.getAction(),
            a.getTarget(), a.getBeforeValue(), a.getAfterValue(), a.getReason()
        )).getContent();
        return ApiResponse.page(content, safePage, safeSize, result.getTotalElements());
    }

    @Transactional
    public void record(int year, int tournamentId, String action, String target,
                       String beforeValue, String afterValue, String reason) {
        recordWithActor(year, tournamentId, currentActorName(), action, target, beforeValue, afterValue, reason);
    }

    @Transactional
    public void recordWithActor(int year, int tournamentId, String actorName, String action, String target,
                                String beforeValue, String afterValue, String reason) {
        AuditLog log = new AuditLog();
        log.setTournamentYear(year);
        log.setTournamentId(tournamentId);
        log.setCreatedAt(OffsetDateTime.now(ZoneId.of("Asia/Seoul")));
        log.setActorName(actorName != null && !actorName.isBlank() ? actorName : "SYSTEM");
        log.setAction(action);
        log.setTarget(target);
        log.setBeforeValue(beforeValue);
        log.setAfterValue(afterValue);
        log.setReason(reason);
        repository.save(log);
    }

    private String currentActorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return "SYSTEM";
        }
        String subject = auth.getName();
        try {
            int userId = Integer.parseInt(subject);
            return users.findById(userId)
                .map(u -> u.getRealName() != null && !u.getRealName().isBlank() ? u.getRealName() : u.getUserName())
                .orElse("ADMIN(" + subject + ")");
        } catch (NumberFormatException ignored) {
            return subject;
        }
    }
}
