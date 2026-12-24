package com.tabletennis.app.domain.entry;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.MatchFormat;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.competition.CompetitionService;
import com.tabletennis.app.domain.criteria.EventCriteria;
import com.tabletennis.app.domain.criteria.EventCriteriaRepository;
import com.tabletennis.app.domain.entry.dto.EntryCreateRequest;
import com.tabletennis.app.domain.entry.dto.EntryPatchRequest;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import com.tabletennis.app.domain.member.Member;
import com.tabletennis.app.domain.member.MemberRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompetitionEntryService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final CompetitionEntryRepository entryRepository;
    private final CompetitionEntryMemberRepository entryMemberRepository;
    private final MemberRepository memberRepository;
    private final CompetitionRepository competitionRepository;
    private final CompetitionService competitionService;
    private final CompetitionGuard competitionGuard;
    private final EventCriteriaRepository criteriaRepository;
    private final EntityManager em;

    public List<EntryResponse> list(int competitionId) {
        return list(competitionId, null, null);
    }

    public List<EntryResponse> list(int competitionId, String entryKind, String teamGenerationType) {
        competitionService.require(competitionId);
        if (entryKind != null && !entryKind.isBlank()
            && !Set.of(CompetitionEntry.KIND_INDIVIDUAL, CompetitionEntry.KIND_PAIR, CompetitionEntry.KIND_TEAM).contains(entryKind)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "entryKind는 INDIVIDUAL, PAIR, TEAM 중 하나여야 합니다.");
        }
        if (teamGenerationType != null && !teamGenerationType.isBlank()
            && !Set.of(CompetitionEntry.GEN_MANUAL, CompetitionEntry.GEN_AUTO).contains(teamGenerationType)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "teamGenerationType은 MANUAL 또는 AUTO여야 합니다.");
        }
        List<CompetitionEntry> entries = entryRepository.findByCompetitionIdOrderByEntryNoAscEntryIdAsc(competitionId);
        if (entryKind != null && !entryKind.isBlank()) {
            entries = entries.stream().filter(e -> entryKind.equals(e.getEntryKind())).toList();
        }
        if (teamGenerationType != null && !teamGenerationType.isBlank()) {
            entries = entries.stream().filter(e -> teamGenerationType.equals(e.getTeamGenerationType())).toList();
        }
        return toResponses(entries);
    }

    public List<EntryResponse> toResponses(List<CompetitionEntry> entries) {
        if (entries.isEmpty()) return List.of();
        List<Long> entryIds = entries.stream().map(CompetitionEntry::getEntryId).toList();
        List<CompetitionEntryMember> links = entryMemberRepository.findByEntryIdInOrderByEntryIdAscMemberOrderAsc(entryIds);
        Set<Long> memberIds = links.stream().map(CompetitionEntryMember::getMemberId).collect(Collectors.toSet());
        Map<Long, Member> memberMap = memberRepository.findAllById(memberIds).stream()
            .collect(Collectors.toMap(Member::getMemberId, m -> m));
        Map<Long, List<Member>> entryMembers = new HashMap<>();
        for (CompetitionEntryMember link : links) {
            Member m = memberMap.get(link.getMemberId());
            if (m != null) {
                entryMembers.computeIfAbsent(link.getEntryId(), k -> new ArrayList<>()).add(m);
            }
        }

        Set<Integer> compIds = entries.stream()
            .map(CompetitionEntry::getCompetitionId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Integer, String> regionScopeByCompId = new HashMap<>();
        for (Competition comp : competitionRepository.findAllById(compIds)) {
            EventCriteria crit = findCriteria(comp).orElse(null);
            regionScopeByCompId.put(comp.getCompetitionId(), resolveRegionScope(comp, crit));
        }

        return entries.stream()
            .map(e -> buildResponse(
                e,
                entryMembers.getOrDefault(e.getEntryId(), List.of()),
                regionScopeByCompId.getOrDefault(e.getCompetitionId(), "LOCAL")
            ))
            .toList();
    }

    public Map<Long, String> displayNamesById(Collection<Long> entryIds) {
        if (entryIds == null || entryIds.isEmpty()) return Map.of();
        List<CompetitionEntry> entries = entryRepository.findAllById(entryIds);
        return toResponses(entries).stream()
            .collect(Collectors.toMap(EntryResponse::entryId, EntryResponse::displayName));
    }

    public static String effectiveDivision(Member m, String regionScope) {
        if ("OPEN".equalsIgnoreCase(regionScope) && m.getOpenDivision() != null && !m.getOpenDivision().isBlank()) {
            return m.getOpenDivision().trim();
        }
        return m.getDivision();
    }

    public static Integer divisionNumeric(String division) {
        if (division == null || division.isBlank()) return null;
        String d = division.trim();
        if ("ACE".equalsIgnoreCase(d)) return -1;
        if ("희망부".equals(d)) return 10;
        if (d.endsWith("부")) {
            String numPart = d.substring(0, d.length() - 1).trim();
            try {
                return Integer.parseInt(numPart);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public String resolveRegionScope(Competition c) {
        return resolveRegionScope(c, findCriteria(c).orElse(null));
    }

    public boolean isTeamCompetition(Competition c) {
        EventCriteria criteria = findCriteria(c).orElse(null);
        String eventType = resolveEventType(c, criteria);
        return "TEAM".equals(eventType) || c.getMatchFormat() == MatchFormat.TEAM;
    }

    private String resolveRegionScope(Competition c, EventCriteria criteria) {
        if (criteria != null && criteria.getRegionScope() != null && !criteria.getRegionScope().isBlank()) {
            return criteria.getRegionScope();
        }
        if (c != null && c.getCompetitionName() != null && c.getCompetitionName().contains("오픈")) {
            return "OPEN";
        }
        return "LOCAL";
    }

    private EntryResponse buildResponse(CompetitionEntry entry, List<Member> members, String regionScope) {
        List<EntryResponse.EntryMemberItem> memberItems = members.stream()
            .map(m -> new EntryResponse.EntryMemberItem(
                m.getMemberId(),
                m.getName(),
                m.getGender(),
                m.getDivision(),
                m.getOpenDivision(),
                m.getClubName(),
                Boolean.TRUE.equals(m.getIsLocal())
            ))
            .toList();

        String memberNames = members.stream()
            .map(Member::getName)
            .collect(Collectors.joining(" / "));

        Integer teamNo = entry.getTeamNo();
        String teamName = teamNo != null ? (teamNo + "팀") : null;
        String displayName = teamName != null
            ? (memberNames.isEmpty() ? teamName : teamName + " (" + memberNames + ")")
            : memberNames;

        String divisionLabel = members.stream()
            .map(m -> effectiveDivision(m, regionScope))
            .collect(Collectors.joining(" / "));

        List<String> clubs = members.stream()
            .map(Member::getClubName)
            .filter(cn -> cn != null && !cn.isBlank())
            .distinct()
            .toList();
        String clubLabel = clubs.isEmpty() ? null : String.join(" / ", clubs);

        return new EntryResponse(
            entry.getEntryId(),
            entry.getEntryNo(),
            entry.getEntryKind(),
            entry.getTeamGenerationType(),
            teamNo,
            teamName,
            displayName,
            memberItems,
            divisionLabel,
            clubLabel,
            entry.getEligibilityStatus(),
            entry.getEligibilityMessage(),
            Boolean.TRUE.equals(entry.getAttended()),
            entry.getSeedNumber()
        );
    }

    public Set<String> clubsForEntry(long entryId) {
        List<CompetitionEntryMember> links = entryMemberRepository.findByEntryIdOrderByMemberOrderAsc(entryId);
        Set<String> clubs = new LinkedHashSet<>();
        for (CompetitionEntryMember link : links) {
            memberRepository.findById(link.getMemberId()).ifPresent(m -> {
                if (m.getClubName() != null && !m.getClubName().isBlank()) {
                    clubs.add(m.getClubName().trim());
                }
            });
        }
        return clubs;
    }

    private String resolveEventType(Competition c, EventCriteria criteria) {
        if (c.getEventType() != null && !c.getEventType().isBlank()) {
            return c.getEventType();
        }
        if (criteria != null) {
            return criteria.getCategory();
        }
        return c.getMatchFormat() != null ? c.getMatchFormat().name() : "SINGLES";
    }

    private Optional<EventCriteria> findCriteria(Competition c) {
        if (c.getCriteriaId() != null) {
            return criteriaRepository.findById(c.getCriteriaId());
        }
        if (c.getCompetitionName() != null) {
            return criteriaRepository.findByName(c.getCompetitionName());
        }
        return Optional.empty();
    }

    @Transactional
    public EntryResponse create(int competitionId, EntryCreateRequest request) {
        Competition c = competitionGuard.lock(competitionId);
        EventCriteria criteria = findCriteria(c).orElse(null);
        String eventType = resolveEventType(c, criteria);
        String regionScope = resolveRegionScope(c, criteria);

        boolean isTeam = "TEAM".equals(eventType) || c.getMatchFormat() == MatchFormat.TEAM;
        boolean isDoubles = !isTeam && ("DOUBLES".equals(eventType) || "MIXED_DOUBLES".equals(eventType) || c.getMatchFormat() == MatchFormat.DOUBLES);
        List<Long> memberIds = request.memberIds();
        String entryKind;
        if (isTeam) {
            if (memberIds.isEmpty()) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "단체전 종목은 최소 1명 이상의 선수를 등록해야 합니다.");
            }
            entryKind = memberIds.size() == 1 ? CompetitionEntry.KIND_INDIVIDUAL : CompetitionEntry.KIND_TEAM;
        } else {
            int expectedSize = isDoubles ? 2 : 1;
            if (memberIds.size() != expectedSize) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    expectedSize == 1 ? "단식 종목은 1명의 선수만 등록해야 합니다." : "복식/혼합복식 종목은 2명의 선수를 등록해야 합니다.");
            }
            entryKind = isDoubles ? CompetitionEntry.KIND_PAIR : CompetitionEntry.KIND_INDIVIDUAL;
        }
        if (new HashSet<>(memberIds).size() != memberIds.size()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "동일 선수를 중복 지정할 수 없습니다.");
        }

        // 0) 단체전 등록 방식 혼합 금지: 개인 선등록(INDIVIDUAL) <-> 수동 팀 등록(MANUAL TEAM)
        if (isTeam) {
            if (CompetitionEntry.KIND_INDIVIDUAL.equals(entryKind)) {
                long existingManualTeams = entryRepository.countByCompetitionIdAndEntryKindAndTeamGenerationType(
                    competitionId, CompetitionEntry.KIND_TEAM, CompetitionEntry.GEN_MANUAL
                );
                if (existingManualTeams > 0) {
                    throw new ApiException(ErrorCode.CONFLICT,
                        "이미 수동 팀 등록 방식이 사용 중인 단체전 종목입니다. 개인 선등록과 수동 팀 등록을 혼합할 수 없습니다.");
                }
            } else if (CompetitionEntry.KIND_TEAM.equals(entryKind)) {
                long existingManualIndividuals = entryRepository.countByCompetitionIdAndEntryKindAndTeamGenerationType(
                    competitionId, CompetitionEntry.KIND_INDIVIDUAL, CompetitionEntry.GEN_MANUAL
                );
                if (existingManualIndividuals > 0) {
                    throw new ApiException(ErrorCode.CONFLICT,
                        "이미 개인 선등록 방식이 사용 중인 단체전 종목입니다. 개인 선등록과 수동 팀 등록을 혼합할 수 없습니다.");
                }
            }
        }

        List<Member> members = new ArrayList<>(memberIds.size());
        for (Long mid : memberIds) {
            Member m = memberRepository.findById(mid)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "존재하지 않는 회원입니다: memberId=" + mid));
            members.add(m);
        }

        // 1) 동일 종목 내 중복 선수 출전 검증 (MANUAL 엔트리 간 중복만 차단, AUTO 편성 팀과는 공존 허용) -> 409 CONFLICT
        for (Member m : members) {
            long dupInComp = ((Number) em.createNativeQuery("""
                select count(*)
                from competition_entry_member cem
                join competition_entry ce on ce.entry_id = cem.entry_id
                where ce.competition_id = :cid
                  and ce.team_generation_type = 'MANUAL'
                  and cem.member_id = :mid
                """)
                .setParameter("cid", competitionId)
                .setParameter("mid", m.getMemberId())
                .getSingleResult()).longValue();
            if (dupInComp > 0) {
                throw new ApiException(ErrorCode.CONFLICT,
                    "이미 해당 종목에 출전 등록된 선수입니다: " + m.getName());
            }
        }

        // 2) 동일 대회 내 개인복식(DOUBLES) <-> 혼합복식(MIXED_DOUBLES) 중복 출전 검증 -> 409 CONFLICT
        if ("DOUBLES".equals(eventType) || "MIXED_DOUBLES".equals(eventType)) {
            String conflictingEventType = "DOUBLES".equals(eventType) ? "MIXED_DOUBLES" : "DOUBLES";
            for (Member m : members) {
                long crossDup = ((Number) em.createNativeQuery("""
                    select count(*)
                    from competition_entry_member cem
                    join competition_entry ce on ce.entry_id = cem.entry_id
                    join competition comp on comp.competition_id = ce.competition_id
                    left join event_criteria ec on ec.criteria_id = comp.criteria_id
                    where comp.tournament_year = :ty
                      and comp.tournament_id = :tid
                      and comp.competition_id <> :cid
                      and coalesce(comp.event_type, ec.category, comp.match_format) = :conflictType
                      and cem.member_id = :mid
                    """)
                    .setParameter("ty", c.getTournamentYear())
                    .setParameter("tid", c.getTournamentId())
                    .setParameter("cid", competitionId)
                    .setParameter("conflictType", conflictingEventType)
                    .setParameter("mid", m.getMemberId())
                    .getSingleResult()).longValue();
                if (crossDup > 0) {
                    throw new ApiException(ErrorCode.CONFLICT,
                        "동일 대회 내 개인복식과 혼합복식에 중복 출전할 수 없습니다: " + m.getName());
                }
            }
        }

        // 3) 자격 자동 판정
        EligibilityResult eligibility = evaluateEligibility(criteria, regionScope, members);

        int nextEntryNo = ((Number) em.createNativeQuery(
            "select coalesce(max(entry_no), 0) + 1 from competition_entry where competition_id = :cid")
            .setParameter("cid", competitionId)
            .getSingleResult()).intValue();

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        CompetitionEntry entry = new CompetitionEntry();
        entry.setCompetitionId(competitionId);
        entry.setEntryNo(nextEntryNo);
        entry.setEntryKind(entryKind);
        entry.setTeamGenerationType(CompetitionEntry.GEN_MANUAL);
        entry.setEligibilityStatus(eligibility.status());
        entry.setEligibilityMessage(eligibility.message());
        entry.setAttended(request.attended() == null || request.attended());
        entry.setSeedNumber(request.seedNumber());
        entry.setNotes(request.notes());
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        entryRepository.saveAndFlush(entry);

        for (int i = 0; i < members.size(); i++) {
            CompetitionEntryMember link = new CompetitionEntryMember();
            link.setEntryId(entry.getEntryId());
            link.setMemberId(members.get(i).getMemberId());
            link.setMemberOrder(i + 1);
            entryMemberRepository.save(link);
        }
        entryMemberRepository.flush();

        return buildResponse(entry, members, regionScope);
    }

    @Transactional
    public EntryResponse patch(int competitionId, long entryId, EntryPatchRequest request) {
        competitionGuard.lock(competitionId);
        CompetitionEntry entry = entryRepository.findByEntryIdAndCompetitionId(entryId, competitionId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "해당 종목의 엔트리를 찾을 수 없습니다."));

        if (request.getAttended() != null) {
            entry.setAttended(request.getAttended());
        }
        if (request.getEligibilityStatus() != null) {
            entry.setEligibilityStatus(request.getEligibilityStatus());
            if ("CONFIRMED".equals(request.getEligibilityStatus()) && !request.isEligibilityMessagePresent()) {
                entry.setEligibilityMessage(null);
            }
        }
        if (request.isEligibilityMessagePresent()) {
            entry.setEligibilityMessage(request.getEligibilityMessage());
        }
        if (request.isSeedNumberPresent()) {
            entry.setSeedNumber(request.getSeedNumber());
        }
        if (request.isNotesPresent()) {
            entry.setNotes(request.getNotes());
        }
        entry.setUpdatedAt(OffsetDateTime.now(SEOUL));
        entryRepository.saveAndFlush(entry);

        return toResponses(List.of(entry)).get(0);
    }

    @Transactional
    public void delete(int competitionId, long entryId) {
        competitionGuard.lock(competitionId);
        CompetitionEntry entry = entryRepository.findByEntryIdAndCompetitionId(entryId, competitionId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "해당 종목의 엔트리를 찾을 수 없습니다."));

        long assignedMatches = ((Number) em.createNativeQuery("""
            select count(*) from "match"
            where competition_id = :cid and (side_a_entry_id = :eid or side_b_entry_id = :eid)
            """)
            .setParameter("cid", competitionId)
            .setParameter("eid", entryId)
            .getSingleResult()).longValue();
        if (assignedMatches > 0) {
            throw new ApiException(ErrorCode.CONFLICT,
                "이미 대진표 경기에 배정된 엔트리는 삭제할 수 없습니다. 대진표를 초기화한 뒤 삭제해 주세요.");
        }

        entryRepository.delete(entry);
        entryRepository.flush();
    }

    private record EligibilityResult(String status, String message) {}

    private EligibilityResult evaluateEligibility(EventCriteria criteria, String regionScope, List<Member> members) {
        if (criteria == null) {
            return new EligibilityResult("CONFIRMED", null);
        }
        List<String> warnings = new ArrayList<>();

        // 1. Gender check
        String reqGender = criteria.getGender();
        if ("M".equals(reqGender)) {
            if (members.stream().anyMatch(m -> !"M".equals(m.getGender()))) {
                warnings.add("성별 기준 불일치(남자부 전용)");
            }
        } else if ("F".equals(reqGender)) {
            if (members.stream().anyMatch(m -> !"F".equals(m.getGender()))) {
                warnings.add("성별 기준 불일치(여자부 전용)");
            }
        } else if ("MIXED".equals(reqGender)) {
            long males = members.stream().filter(m -> "M".equals(m.getGender())).count();
            long females = members.stream().filter(m -> "F".equals(m.getGender())).count();
            if (males != 1 || females != 1) {
                warnings.add("성별 기준 불일치(남+여 혼성 페어 필요)");
            }
        }

        // 2. Region scope check
        if ("LOCAL".equals(criteria.getRegionScope())) {
            List<String> nonLocals = members.stream()
                .filter(m -> !Boolean.TRUE.equals(m.getIsLocal()))
                .map(Member::getName)
                .toList();
            if (!nonLocals.isEmpty()) {
                warnings.add("관내 참가 자격 확인 필요(" + String.join(", ", nonLocals) + ")");
            }
        }

        // 3. Silver birth year check (if birthYear is present on member)
        if (criteria.getName() != null && criteria.getName().contains("실버")) {
            for (Member m : members) {
                if (m.getBirthYear() != null && m.getBirthYear() > 1960) {
                    warnings.add("실버부 연령 기준 확인 필요(" + m.getName() + ": " + m.getBirthYear() + "년생)");
                }
            }
        }

        // 4. Division / division-sum check (using regionScope-based effective division)
        if (criteria.getHandicapSumMin() != null || criteria.getHandicapSumMax() != null) {
            Integer allowedIndMin = individualMinForCriteria(criteria);
            Integer allowedIndMax = individualMaxForCriteria(criteria);
            List<Integer> nums = new ArrayList<>();
            boolean invalidDiv = false;
            for (Member m : members) {
                String effDiv = effectiveDivision(m, regionScope);
                Integer d = divisionNumeric(effDiv);
                if (d == null) {
                    warnings.add("부수합 산정 불가 부수(" + m.getName() + ": " + effDiv + ")");
                    invalidDiv = true;
                } else {
                    nums.add(d);
                    if (allowedIndMin != null && allowedIndMax != null && (d < allowedIndMin || d > allowedIndMax)) {
                        warnings.add("개인 부수 범위 불일치(" + m.getName() + ": " + effDiv + ")");
                    }
                }
            }
            if (!invalidDiv && nums.size() == members.size()) {
                int sum = nums.stream().mapToInt(Integer::intValue).sum();
                Integer min = criteria.getHandicapSumMin();
                Integer max = criteria.getHandicapSumMax();
                if ((min != null && sum < min) || (max != null && sum > max)) {
                    String rangeLabel = (min != null && max != null) ? (min + "~" + max)
                        : (min != null ? (min + " 이상") : (max + " 이하"));
                    warnings.add("부수합 기준 불일치(현재 합 " + sum + ", 기준 " + rangeLabel + ")");
                }
            }
        } else {
            for (Member m : members) {
                String effDiv = effectiveDivision(m, regionScope);
                if (!matchesIndividualDivisionRange(criteria.getDivisionRange(), effDiv, m)) {
                    warnings.add("부수 기준 불일치(" + m.getName() + ": " + effDiv
                        + ", 기준: " + criteria.getDivisionRange() + ")");
                }
            }
        }

        if (warnings.isEmpty()) {
            return new EligibilityResult("CONFIRMED", null);
        }
        return new EligibilityResult("WARNING", String.join("; ", warnings));
    }

    private Integer individualMinForCriteria(EventCriteria criteria) {
        String desc = criteria.getDescription() != null ? criteria.getDescription() : "";
        if (desc.contains("ACE")) return -1;
        if (desc.contains("4~9부")) return 4;
        if (desc.contains("5부~9부")) return 5;
        if (desc.contains("7부~9부")) return 7;
        return null;
    }

    private Integer individualMaxForCriteria(EventCriteria criteria) {
        String desc = criteria.getDescription() != null ? criteria.getDescription() : "";
        if (desc.contains("6부")) return 6;
        if (desc.contains("9부")) return 9;
        return null;
    }

    private boolean matchesIndividualDivisionRange(String range, String effectiveDivision, Member member) {
        if (range == null || range.isBlank()) return true;
        String r = range.trim();
        if ("희망부".equals(r)) {
            return "희망부".equals(effectiveDivision) || Boolean.TRUE.equals(member.getIsHopeEligible());
        }
        Integer num = divisionNumeric(effectiveDivision);
        if (num == null) return false;
        return switch (r) {
            case "ACE ~ 3부" -> num >= -3 && num <= 3;
            case "1부 ~ 3부" -> num >= 1 && num <= 3;
            case "4부 ~ 5부" -> num >= 4 && num <= 5;
            case "6부" -> num == 6;
            case "7부" -> num == 7;
            case "8부" -> num == 8;
            case "9부" -> num == 9;
            case "1~7부" -> num >= 1 && num <= 7;
            default -> true;
        };
    }
}
