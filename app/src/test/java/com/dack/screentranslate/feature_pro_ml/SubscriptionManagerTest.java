package com.dack.screentranslate.feature_pro_ml;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.dack.screentranslate.feature_pro_ml.payment.PayOsPaymentData;
import com.dack.screentranslate.feature_pro_ml.payment.PayOsPaymentService;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;

import org.junit.Test;

/**
 * Unit test cho phân quyền Free/Pro ({@link SubscriptionManager})
 * và các hàm nghiệp vụ thanh toán PayOS ({@link PayOsPaymentService}, {@link PayOsPaymentData}).
 */
public class SubscriptionManagerTest {

    @Test
    public void freeTier_allowsOnlyEnglishAndVietnamese() {
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(false, "en"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(false, "vi"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(false, "en-US"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(false, "vi_VN"));

        assertFalse(SubscriptionManager.isLanguageAllowedForTier(false, "ja"));
        assertFalse(SubscriptionManager.isLanguageAllowedForTier(false, "ko"));
        assertFalse(SubscriptionManager.isLanguageAllowedForTier(false, "zh"));
        assertFalse(SubscriptionManager.isLanguageAllowedForTier(false, "fr"));
        assertFalse(SubscriptionManager.isLanguageAllowedForTier(false, ""));
        assertFalse(SubscriptionManager.isLanguageAllowedForTier(false, null));
    }

    @Test
    public void proTier_allowsAllSupportedLanguages() {
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(true, "en"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(true, "vi"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(true, "ja"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(true, "ko"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(true, "zh-CN"));
        assertTrue(SubscriptionManager.isLanguageAllowedForTier(true, "fr"));
        assertFalse(SubscriptionManager.isLanguageAllowedForTier(true, "   "));
    }

    @Test
    public void subscriptionActive_checksFlagAndExpiration() {
        long now = 1_700_000_000_000L;
        assertFalse(SubscriptionManager.isSubscriptionActive(false, now + 10_000L, now));
        assertTrue(SubscriptionManager.isSubscriptionActive(true, 0L, now));
        assertTrue(SubscriptionManager.isSubscriptionActive(true, now + 60_000L, now));
        assertFalse(SubscriptionManager.isSubscriptionActive(true, now - 1L, now));
    }

    @Test
    public void computeNextExpiresAtMillis_preservesLifetimeAndStacksActiveTimedPlans() {
        long now = 1_700_000_000_000L;
        long thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L;

        // Free user purchasing 30-day plan -> now + 30 days
        assertEquals(now + thirtyDaysMs,
                SubscriptionManager.computeNextExpiresAtMillis(false, 0L, now, 30));

        // Active timed Pro user renewing 30 days -> stacks onto existing future expiry
        long futureExpiry = now + 10_000_000L;
        assertEquals(futureExpiry + thirtyDaysMs,
                SubscriptionManager.computeNextExpiresAtMillis(true, futureExpiry, now, 30));

        // Active lifetime Pro user (expiresAt == 0L) purchasing/testing 30-day plan -> stays 0L (lifetime)!
        assertEquals(0L,
                SubscriptionManager.computeNextExpiresAtMillis(true, 0L, now, 30));

        // Purchasing lifetime plan (durationDays <= 0) -> 0L
        assertEquals(0L,
                SubscriptionManager.computeNextExpiresAtMillis(false, 0L, now, 0));
    }

    @Test
    public void payOsSignature_matchesStandardHmacSha256() throws Exception {
        String signature = PayOsPaymentService.createSignature(
                2000,
                "https://example.com/cancel",
                "ST Pro Demo 7 ngay",
                123456L,
                "https://example.com/return",
                "test_checksum_key"
        );

        assertEquals(64, signature.length());
        assertEquals("7bae8d8f1a662762367445042f4abfa5c454b29d3887a342a9550a0e81e2b93c", signature);
    }

    @Test
    public void sanitizeDescription_removesAccentsAndEnforcesMaxLength25() {
        assertEquals("Nang cap goi Pro 1 thang",
                PayOsPaymentService.sanitizeDescription("Nâng cấp gói Pro 1 tháng"));

        String longInput = "Thanh toán nâng cấp gói Screen Translate Pro siêu dài vượt 25 ký tự";
        String sanitized = PayOsPaymentService.sanitizeDescription(longInput);
        assertTrue(sanitized.length() <= 25);

        assertEquals("Nang cap Pro", PayOsPaymentService.sanitizeDescription("   "));
    }

    @Test
    public void paymentData_buildsVietQrUrlAndChecksStatus() {
        PayOsPaymentData paid = new PayOsPaymentData(
                987654L,
                29_000,
                29_000,
                "ST Pro 1 thang",
                "https://pay.payos.vn/web/abc",
                "000201010212",
                "970422",
                "VQRQA12345",
                "NGUYEN VAN A",
                PayOsPaymentData.STATUS_PAID
        );

        assertTrue(paid.isPaid());
        assertFalse(paid.isCancelledOrExpired());
        String qrUrl = paid.buildVietQrImageUrl();
        assertTrue(qrUrl.startsWith("https://img.vietqr.io/image/970422-VQRQA12345-compact2.png?amount=29000"));
        assertTrue(qrUrl.contains("addInfo=ST+Pro+1+thang"));
    }
}
