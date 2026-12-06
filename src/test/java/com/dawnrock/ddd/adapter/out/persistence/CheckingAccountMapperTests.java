package com.dawnrock.ddd.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.domain.model.AccountNumber;
import com.dawnrock.ddd.domain.model.CheckingAccount;
import com.dawnrock.ddd.domain.model.CurrencyConversion;
import com.dawnrock.ddd.domain.model.CustomerSegment;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.support.TestAccounts;

class CheckingAccountMapperTests {

    private static final AccountNumber OTHER = new AccountNumber("ES8099990001450000000001");

    /** Alto patrimonio con 500: apertura, retirada rechazada, transferencia enviada y revisión de segmento pendiente. */
    private static CheckingAccount accountWithHistory() {
        CheckingAccount account = TestAccounts.anAccount().segment(CustomerSegment.HIGH_NET_WORTH).initialDeposit("500.00").open();
        account.deposit(MonetaryAmount.euros("25.00"));
        account.tryWithdraw(MonetaryAmount.euros("5000.00"));
        account.tryWithdrawForTransfer(MonetaryAmount.euros("100.00"), OTHER);
        account.pullDomainEvents();
        return account;
    }

    @Test
    @DisplayName("Una cuenta pasa a su fila y vuelve sin cambiar ningún dato")
    void anAccountGoesToItsRowAndBackWithoutChangingAnyData() {
        CheckingAccount original = accountWithHistory();

        CheckingAccount leida = CheckingAccountMapper.toDomain(
                CheckingAccountMapper.copyInto(original, new CheckingAccountEntity(original.id())));

        assertThat(leida.id()).isEqualTo(original.id());
        assertThat(leida.accountNumber()).isEqualTo(original.accountNumber());
        assertThat(leida.primaryHolder()).isEqualTo(original.primaryHolder());
        assertThat(leida.primaryHolder().fullName()).isEqualTo(original.primaryHolder().fullName());
        assertThat(leida.primaryHolder().taxId()).isEqualTo(original.primaryHolder().taxId());
        assertThat(leida.primaryHolder().segment()).isEqualTo(CustomerSegment.HIGH_NET_WORTH);
        assertThat(leida.currentBalance()).isEqualTo(MonetaryAmount.euros("425.00"));
        assertThat(leida.nextSegmentReview()).isEqualTo(original.nextSegmentReview()).isPresent();
        assertThat(leida.transactions()).usingRecursiveFieldByFieldElementComparator()
                .containsExactlyElementsOf(original.transactions());
        assertThat(leida.pullDomainEvents()).isEmpty();
    }

    @Test
    @DisplayName("Al guardar de nuevo una cuenta solo se añaden a su fila los movimientos nuevos")
    void savingAgainOnlyAddsTheNewTransactions() {
        CheckingAccount account = accountWithHistory();
        CheckingAccountEntity fila = CheckingAccountMapper.copyInto(account, new CheckingAccountEntity(account.id()));
        TransactionEntity primera = fila.transactions.getFirst();

        account.deposit(MonetaryAmount.euros("10.00"));
        CheckingAccountMapper.copyInto(account, fila);

        assertThat(fila.transactions).hasSize(5);
        assertThat(fila.transactions.getFirst()).isSameAs(primera);
        assertThat(fila.transactions.getLast().position).isEqualTo(4);
        assertThat(fila.transactions.getLast().occurredOn).isBeforeOrEqualTo(Instant.now());
        assertThat(fila.balance).isEqualByComparingTo("435.00");
    }

    @Test
    @DisplayName("Un ingreso convertido pasa a su fila y vuelve con su importe original, su divisa y su tipo aplicado")
    void aConvertedDepositGoesToItsRowAndBackWithItsOriginalAmountCurrencyAndAppliedRate() {
        CheckingAccount account = TestAccounts.anAccount().initialDeposit("500.00").open();
        CurrencyConversion conversion = new CurrencyConversion(
                new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP")),
                new BigDecimal("1.16415"), MonetaryAmount.euros("116.42"));
        account.deposit(conversion);

        CheckingAccountEntity row = CheckingAccountMapper.copyInto(account, new CheckingAccountEntity(account.id()));
        CheckingAccount read = CheckingAccountMapper.toDomain(row);

        TransactionEntity converted = row.transactions.get(1);
        assertThat(converted.originalAmount).isEqualByComparingTo("100.00");
        assertThat(converted.originalCurrency).isEqualTo("GBP");
        assertThat(converted.exchangeRate).isEqualByComparingTo("1.16415");
        assertThat(converted.amount).isEqualByComparingTo("116.42");
        assertThat(read.transactions().get(1).conversion()).contains(conversion);
        assertThat(read.currentBalance()).isEqualTo(MonetaryAmount.euros("616.42"));
    }

    @Test
    @DisplayName("Los movimientos sin cambio de divisa se guardan sin sus columnas y se leen sin cambio")
    void transactionsWithoutConversionAreStoredWithoutItsColumnsAndReadWithoutIt() {
        CheckingAccount account = accountWithHistory();

        CheckingAccountEntity row = CheckingAccountMapper.copyInto(account, new CheckingAccountEntity(account.id()));

        assertThat(row.transactions).allSatisfy(transaction -> {
            assertThat(transaction.originalAmount).isNull();
            assertThat(transaction.originalCurrency).isNull();
            assertThat(transaction.exchangeRate).isNull();
        });
        assertThat(CheckingAccountMapper.toDomain(row).transactions())
                .allSatisfy(transaction -> assertThat(transaction.conversion()).isEmpty());
    }
}
