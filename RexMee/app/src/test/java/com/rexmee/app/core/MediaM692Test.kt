package com.rexmee.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** M6-92: only allowlisted OSS response codes may enter the debug journal. */
class MediaM692Test {
    @Test fun readsOnlyOssErrorCode() {
        assertEquals("SignatureDoesNotMatch",
            QuarkScrapeAssetUploader.safeOssErrorCode(
                "<Error><Code>SignatureDoesNotMatch</Code><Message>must not log signing material</Message></Error>"))
        assertEquals("InvalidDigest",
            QuarkScrapeAssetUploader.safeOssErrorCode(
                "<Error><Code>InvalidDigest</Code><RequestId>opaque</RequestId></Error>"))
    }

    @Test fun ignoresUntrustedErrorBodyAndNonXml() {
        assertEquals("unreported",
            QuarkScrapeAssetUploader.safeOssErrorCode("<html>unauthorized cookie=secret</html>"))
        assertEquals("unreported",
            QuarkScrapeAssetUploader.safeOssErrorCode(
                "<Code><Authorization>token</Authorization></Code>"))
        assertEquals("unreported",
            QuarkScrapeAssetUploader.safeOssErrorCode(
                "<Code>" + "X".repeat(65) + "</Code>"))
    }
}
