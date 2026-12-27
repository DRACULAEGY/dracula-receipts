package tech.bogomolov.incomingsmsgateway;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The shapes a real wallet message can put a phone number in. */
public class WalletSmsParserTest {

    @Test
    public void readsNumberWithSpacesAndCountryCode() {
        String body = "تم تحويل مبلغ 250.00 جنيه من +20 101 234 5678 إلى محفظتك. رقم العملية 123456789";
        assertEquals("01012345678", WalletSmsParser.extractSender(body));
    }

    @Test
    public void readsNumberInParenthesesAndDashes() {
        String body = "تم استلام 100 جنيه من (010) 1234-5678 رقم العملية 998877";
        assertEquals("01012345678", WalletSmsParser.extractSender(body));
    }

    @Test
    public void readsArabicIndicDigits() {
        String body = "تم تحويل مبلغ ٣٠٠ جنيه من ٠١٠١٢٣٤٥٦٧٨ رقم العملية ٥٥٤٤٣٣";
        String normalized = WalletSmsParser.normalizeDigits(body);
        assertEquals("01012345678", WalletSmsParser.extractSender(normalized));
    }

    @Test
    public void findsBareMobileWhenThereIsNoFromWord() {
        String body = "استلمت 50 جنيه على 01012345678 رقم العملية 445566";
        assertEquals("01012345678", WalletSmsParser.extractSender(body));
    }

    @Test
    public void readsNumberAfterTheWordForWallet() {
        String body = "تم تحويل 700 جنيه من محفظة 01112223344 رقم العملية 556677";
        assertEquals("01112223344", WalletSmsParser.extractSender(body));
    }

    @Test
    public void leavesABalanceMessageWithoutANumber() {
        String body = "رصيد حسابك في فودافون كاش الحالي 2320.72 جنيه. تاريخ العملية: 02:21 26-12-25 "
                + "رقم العملية: 027236730991. دلوقتي تقدر تتابع المتبقي من الحد اليومي والشهري";
        assertNull(WalletSmsParser.extractSender(body));
    }
}
