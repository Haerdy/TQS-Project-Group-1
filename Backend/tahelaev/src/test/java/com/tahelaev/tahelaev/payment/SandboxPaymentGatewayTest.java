package com.tahelaev.tahelaev.payment;

import java.time.ZoneId;
import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SandboxPaymentGatewayTest {

    /** 17 December 2026: cards expiring in 12/2026 are still valid, 11/2026 have expired. */
    private static final Clock NOW = Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC);

    private final SandboxPaymentGateway gateway = new SandboxPaymentGateway(NOW);

    @Requirement("TG-525")
    @Test
    void anApprovedCardIsChargedAndOnlyItsLastFourDigitsAreKept() {
        PaymentReceipt receipt = gateway.charge(49.15f, card(SandboxPaymentGateway.APPROVED_CARD));

        assertThat(receipt.reference()).startsWith("sbx_");
        assertThat(receipt.cardLast4()).isEqualTo("4242");
        assertThat(receipt.amount()).isEqualTo(49.15f);
        assertThat(receipt.paidAt()).isEqualTo(LocalDateTime.of(2026, 12, 17, 10, 0));
    }

    @Requirement("TG-525")
    @Test
    void eachChargeGetsItsOwnReference() {
        String first = gateway.charge(10f, card(SandboxPaymentGateway.APPROVED_CARD)).reference();
        String second = gateway.charge(10f, card(SandboxPaymentGateway.APPROVED_CARD)).reference();

        assertThat(first).isNotEqualTo(second);
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(strings = {"4242 4242 4242 4242", "4242-4242-4242-4242", "5555555555554444"})
    void anyOtherValidCardNumberIsApprovedWhateverItsSeparators(String number) {
        assertThat(gateway.charge(10f, card(number)).cardLast4()).hasSize(4);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "4000000000000002 | Payment declined: the card was refused",
            "4000000000009995 | Payment declined: insufficient funds"
    })
    @Requirement("TG-525")
    void theSandboxDeclineCardsAreRefused(String number, String message) {
        assertThatThrownBy(() -> gateway.charge(10f, card(number)))
                .isInstanceOf(PaymentDeclinedException.class)
                .hasMessage(message);
    }

    @Requirement("TG-525")
    @Test
    void aCardIsValidUntilTheEndOfItsExpiryMonth() {
        assertThat(gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, 2026, "123")))
                .isNotNull();
        assertThatThrownBy(() -> gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 11, 2026, "123")))
                .isInstanceOf(PaymentDeclinedException.class)
                .hasMessage("Payment declined: the card has expired");
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(strings = {"4242424242424241", "424242424242", "42424242424242424242", "4242abcd42424242", ""})
    void aMalformedCardNumberIsABadRequest(String number) {
        assertThatThrownBy(() -> gateway.charge(10f, card(number)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card number is invalid");
    }

    @Requirement("TG-525")
    @Test
    void aNullCardNumberIsABadRequest() {
        assertThatThrownBy(() -> gateway.charge(10f, card(null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card number is invalid");
    }

    @Requirement("TG-525")
    @Test
    void cardNumbersFrom13To19DigitsAreAccepted() {
        assertThat(gateway.charge(10f, card("4222222222222")).cardLast4()).isEqualTo("2222");
        assertThat(gateway.charge(10f, card("4000000000000000006")).cardLast4()).isEqualTo("0006");
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(strings = {"12", "12345", "12a"})
    void aSecurityCodeMustHaveThreeOrFourDigits(String cvc) {
        assertThatThrownBy(() -> gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, 2099, cvc)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card security code is invalid");
    }

    @Requirement("TG-525")
    @Test
    void threeAndFourDigitSecurityCodesAreAccepted() {
        assertThat(gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, 2099, "123"))).isNotNull();
        assertThat(gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, 2099, "1234"))).isNotNull();
    }

    @Requirement("TG-525")
    @Test
    void aMissingSecurityCodeIsABadRequest() {
        assertThatThrownBy(() -> gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, 2099, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card security code is invalid");
    }

    @Requirement("TG-525")
    @ParameterizedTest(name = "{0}/{1}")
    @CsvSource({"0, 2099", "13, 2099", "12, 1999"})
    void anImpossibleExpiryDateIsABadRequest(int month, int year) {
        assertThatThrownBy(() -> gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, month, year, "123")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card expiry date is invalid");
    }

    @Requirement("TG-525")
    @Test
    void theLastRepresentableExpiryYearIsAccepted() {
        assertThat(gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, 9999, "123")))
                .isNotNull();
    }

    /** Past 9999, and far past what YearMonth can hold: a 400, not a DateTimeException (500). */
    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(ints = {10000, 1_000_000_000, Integer.MAX_VALUE})
    void anExpiryYearAfter9999IsABadRequest(int year) {
        assertThatThrownBy(() -> gateway.charge(10f, new CardDetails(SandboxPaymentGateway.APPROVED_CARD, 12, year, "123")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card expiry date is invalid");
    }

    /** 4242… written with Arabic-Indic and fullwidth digits: Character.isDigit accepts them, the gateway must not. */
    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(strings = {
            "٤٢٤٢٤٢٤٢٤٢٤٢٤٢٤٢",
            "４２４２４２４２４２４２４２４２"
    })
    void cardNumbersWithNonAsciiDigitsAreABadRequest(String number) {
        assertThatThrownBy(() -> gateway.charge(10f, card(number)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card number is invalid");
        assertThat(SandboxPaymentGateway.passesLuhn(number)).isFalse();
    }

    @Requirement("TG-525")
    @Test
    void aMissingCardIsABadRequest() {
        assertThatThrownBy(() -> gateway.charge(10f, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Card details are required");
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(floats = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
    void aNonFiniteAmountCannotBeCharged(float amount) {
        assertThatThrownBy(() -> gateway.charge(amount, card(SandboxPaymentGateway.APPROVED_CARD)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Payment amount must be greater than zero");
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(floats = {0f, -1f})
    void onlyAPositiveAmountCanBeCharged(float amount) {
        assertThatThrownBy(() -> gateway.charge(amount, card(SandboxPaymentGateway.APPROVED_CARD)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Payment amount must be greater than zero");
    }

    @Requirement("TG-525")
    @Test
    void aSandboxChargeCanBeRefunded() {
        String reference = gateway.charge(10f, card(SandboxPaymentGateway.APPROVED_CARD)).reference();

        assertThat(gateway.refund(reference)).isEqualTo(LocalDateTime.of(2026, 12, 17, 10, 0));
    }

    @Requirement("TG-525")
    @Test
    void refundingTheSameChargeTwiceReturnsTheFirstRefund() {
        MovableClock clock = new MovableClock(Instant.parse("2026-12-17T10:00:00Z"));
        SandboxPaymentGateway movingGateway = new SandboxPaymentGateway(clock);
        String reference = movingGateway.charge(10f, card(SandboxPaymentGateway.APPROVED_CARD)).reference();

        LocalDateTime first = movingGateway.refund(reference);
        clock.now = Instant.parse("2026-12-17T11:30:00Z");

        assertThat(movingGateway.refund(reference)).isEqualTo(first).isEqualTo(LocalDateTime.of(2026, 12, 17, 10, 0));
        String other = movingGateway.charge(10f, card(SandboxPaymentGateway.APPROVED_CARD)).reference();
        assertThat(movingGateway.refund(other)).isEqualTo(LocalDateTime.of(2026, 12, 17, 11, 30));
    }

    @Requirement("TG-525")
    @ParameterizedTest
    @ValueSource(strings = {"ch_live_123", ""})
    void anUnknownReferenceCannotBeRefunded(String reference) {
        assertThatThrownBy(() -> gateway.refund(reference)).isInstanceOf(BadRequestException.class);
    }

    @Requirement("TG-525")
    @Test
    void aNullReferenceCannotBeRefunded() {
        assertThatThrownBy(() -> gateway.refund(null)).isInstanceOf(BadRequestException.class);
    }

    @Requirement("TG-525")
    @Test
    void cardDetailsNeverPrintTheNumberOrSecurityCode() {
        assertThat(card(SandboxPaymentGateway.APPROVED_CARD).toString()).doesNotContain("4242").doesNotContain("123");
    }

    /** A clock the test can move forward. */
    private static final class MovableClock extends Clock {
        private Instant now;

        private MovableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static CardDetails card(String number) {
        return new CardDetails(number, 12, 2099, "123");
    }
}
