package com.dawnrock.ddd.adapter.out.persistence;

import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalEntryRepositoryContract;

class InMemoryJournalEntryRepositoryTests extends JournalEntryRepositoryContract {

    @Override
    protected JournalEntryRepository createRepository() {
        return new InMemoryJournalEntryRepository();
    }
}
