package com.pos.core;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pos.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class BrandingSettingsIntegrationTest extends IntegrationTestBase {

    /** A 1×1 transparent PNG. */
    private static final String PNG = "data:image/png;base64,"
            + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";

    @Test
    void logoAndShopDetailsAreSavedAndReadBack() throws Exception {
        String admin = adminToken();
        mvc.perform(put("/settings").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"shop.logo\":\"" + PNG + "\",\"shop.tagline\":\"Streetwear, made in Lahore\","
                        + "\"shop.tax-no\":\"1234567-8\",\"shop.website\":\"urbangridpk.com\",\"shop.social\":\"@urbangridpk\","
                        + "\"receipt.policy\":\"Exchange within 7 days with this slip.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$['shop.logo']").value(PNG))
                .andExpect(jsonPath("$['shop.tax-no']").value("1234567-8"));
        mvc.perform(get("/settings").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$['receipt.policy']").value("Exchange within 7 days with this slip."));

        // Only small raster pictures: an SVG (it can carry script) or anything else is refused
        mvc.perform(put("/settings").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"shop.logo\":\"data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(put("/settings").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"shop.logo\":\"https://example.com/logo.png\"}"))
                .andExpect(status().isBadRequest());

        // Removing the logo
        mvc.perform(put("/settings").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"shop.logo\":\"\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$['shop.logo']").value(""));
    }
}
