package com.tabletennis.app.domain.match;

import com.tabletennis.app.domain.entry.CompetitionEntryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.Collection;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CompetitionEntryDisplayResolver {
    private final CompetitionEntryService entryService;

    public Map<Long, String> resolveDisplayNames(Collection<Long> entryIds) {
        return entryService.displayNamesById(entryIds);
    }
}
