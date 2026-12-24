package com.tabletennis.app.domain.entry;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;

public interface CompetitionEntryMemberRepository extends JpaRepository<CompetitionEntryMember, Long> {
    List<CompetitionEntryMember> findByEntryIdOrderByMemberOrderAsc(Long entryId);
    List<CompetitionEntryMember> findByEntryIdInOrderByEntryIdAscMemberOrderAsc(Collection<Long> entryIds);
    boolean existsByMemberId(Long memberId);
    void deleteByEntryIdIn(Collection<Long> entryIds);
}
