package com.dawnrock.ddd.adapter.out.persistence;

import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepositoryContract;

class InMemoryCurrencyQuoteRepositoryTests extends CurrencyQuoteRepositoryContract {

    @Override
    protected CurrencyQuoteRepository createRepository() {
        return new InMemoryCurrencyQuoteRepository();
    }
}
