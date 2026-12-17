package com.tahelaev.tahelaev.payment;

import com.tahelaev.tahelaev.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Simulated payment gateway: no network, no real money. Like the simulated robots, it behaves
 * deterministically so tests and demos can pick the outcome with a test card number:
 * <ul>
 *   <li>{@value #DECLINED_CARD} is declined,</li>
 *   <li>{@value #INSUFFICIENT_FUNDS_CARD} is declined for insufficient funds,</li>
 *   <li>any other valid card number (Luhn check), e.g. {@value #APPROVED_CARD}, is approved.</li>
 * </ul>
 * A card is valid until the last day of its expiry month.
 */
@Component
public class SandboxPaymentGateway implements PaymentGateway {

    public static final String APPROVED_CARD = "4242424242424242";
    public static final String DECLINED_CARD = "4000000000000002";
    public static final String INSUFFICIENT_FUNDS_CARD = "4000000000009995";

    static final String MISSING_CARD = "Card details are required";
    static final String INVALID_NUMBER = "Card number is invalid";
    static final String INVALID_EXPIRY = "Card expiry date is invalid";
    static final String INVALID_CVC = "Card security code is invalid";
    static final String INVALID_AMOUNT = "Payment amount must be greater than zero";
    static final String DECLINED = "Payment declined: the card was refused";
    static final String INSUFFICIENT_FUNDS = "Payment declined: insufficient funds";
    static final String EXPIRED = "Payment declined: the card has expired";
    static final String REFERENCE_PREFIX = "sbx_";
    /** {@link YearMonth} cannot represent every int year; no real card expires after this one. */
    static final int MAX_EXPIRY_YEAR = 9999;

    private static final Map<String, String> DECLINES = Map.of(
            DECLINED_CARD, DECLINED,
            INSUFFICIENT_FUNDS_CARD, INSUFFICIENT_FUNDS);

    private final Clock clock;
    /** Refunds already made, by reference, so a repeated refund returns the first one (idempotent). */
    private final ConcurrentMap<String, LocalDateTime> refunds = new ConcurrentHashMap<>();

    public SandboxPaymentGateway(Clock clock) {
        this.clock = clock;
    }

    @Override
    public PaymentReceipt charge(float amount, CardDetails card) {
        // NaN and infinity are not "<= 0", so they need their own check.
        if (!Float.isFinite(amount) || amount <= 0) {
            throw new BadRequestException(INVALID_AMOUNT);
        }
        if (card == null) {
            throw new BadRequestException(MISSING_CARD);
        }
        String number = digitsOf(card.number());
        if (number.length() < 13 || number.length() > 19 || !passesLuhn(number)) {
            throw new BadRequestException(INVALID_NUMBER);
        }
        if (card.cvc() == null || !card.cvc().matches("\\d{3,4}")) {
            throw new BadRequestException(INVALID_CVC);
        }
        if (card.expiryMonth() < 1 || card.expiryMonth() > 12
                || card.expiryYear() < 2000 || card.expiryYear() > MAX_EXPIRY_YEAR) {
            throw new BadRequestException(INVALID_EXPIRY);
        }
        if (YearMonth.of(card.expiryYear(), card.expiryMonth()).isBefore(YearMonth.now(clock))) {
            throw new PaymentDeclinedException(EXPIRED);
        }
        String decline = DECLINES.get(number);
        if (decline != null) {
            throw new PaymentDeclinedException(decline);
        }
        return new PaymentReceipt(REFERENCE_PREFIX + UUID.randomUUID(),
                number.substring(number.length() - 4), amount, LocalDateTime.now(clock));
    }

    @Override
    public LocalDateTime refund(String reference) {
        if (reference == null || !reference.startsWith(REFERENCE_PREFIX)) {
            throw new BadRequestException("Unknown payment reference");
        }
        return refunds.computeIfAbsent(reference, ignored -> LocalDateTime.now(clock));
    }

    /** Card numbers are often typed with spaces or dashes. */
    private static String digitsOf(String number) {
        return number == null ? "" : number.replaceAll("[\\s-]", "");
    }

    static boolean passesLuhn(String number) {
        // ASCII only: Character.isDigit also accepts other scripts' digits (e.g. Arabic-Indic, fullwidth),
        // which "charAt(i) - '0'" below would turn into wrong values.
        if (!number.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return false;
        }
        int sum = 0;
        boolean doubleIt = false;
        for (int i = number.length() - 1; i >= 0; i--) {
            int digit = number.charAt(i) - '0';
            if (doubleIt) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }
}
