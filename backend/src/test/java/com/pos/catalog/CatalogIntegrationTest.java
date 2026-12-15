package com.pos.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import com.pos.catalog.importer.ExcelProductImporter;
import com.pos.catalog.service.Barcodes;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

class CatalogIntegrationTest extends IntegrationTestBase {

    @Autowired ExcelProductImporter excel;

    private String article() {
        return "T" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
    }

    private MvcResult createProduct(String token, String article) throws Exception {
        return mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Bomber Jacket\","
                                + "\"sizes\":[\"M\",\"L\"],\"colours\":[\"Black\",\"Navy\"],\"price\":7000}"))
                .andExpect(status().isCreated()).andReturn();
    }

    @Test
    void sizeTimesColourMakesVariantsWithValidUniqueBarcodes() throws Exception {
        MvcResult r = createProduct(adminToken(), article());
        List<String> barcodes = JsonPath.read(body(r), "$.variants[*].barcode");
        List<String> skus = JsonPath.read(body(r), "$.variants[*].sku");
        assertThat(barcodes).hasSize(4).doesNotHaveDuplicates().allMatch(Barcodes::isValidEan13);
        assertThat(skus).hasSize(4).doesNotHaveDuplicates();
    }

    @Test
    void scanFindsTheVariantAndPriceChangeIsKept() throws Exception {
        String admin = adminToken();
        MvcResult r = createProduct(admin, article());
        String barcode = JsonPath.read(body(r), "$.variants[0].barcode");
        Integer variantId = JsonPath.read(body(r), "$.variants[0].id");

        mvc.perform(get("/catalog/variants/lookup").param("code", barcode).header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(7000.0));

        mvc.perform(put("/catalog/variants/" + variantId).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":6300,\"priceChangeReason\":\"Winter sale\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/catalog/variants/" + variantId + "/price-history").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$[0].oldPrice").value(7000.0))
                .andExpect(jsonPath("$[0].newPrice").value(6300.0))
                .andExpect(jsonPath("$[0].reason").value("Winter sale"));
    }

    @Test
    void cashierCanScanButNotChangePrices() throws Exception {
        MvcResult r = createProduct(adminToken(), article());
        Integer variantId = JsonPath.read(body(r), "$.variants[0].id");
        String cashier = readyUser("CASHIER");
        mvc.perform(put("/catalog/variants/" + variantId).header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"price\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateBarcodeIsRefused() throws Exception {
        String admin = adminToken();
        MvcResult a = createProduct(admin, article());
        String taken = JsonPath.read(body(a), "$.variants[0].barcode");
        MvcResult b = createProduct(admin, article());
        Integer other = JsonPath.read(body(b), "$.variants[0].id");
        mvc.perform(put("/catalog/variants/" + other).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"barcode\":\"" + taken + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BARCODE_TAKEN"));
    }

    @Test
    void excelDryRunCountsWithoutSavingAndRealRunIsRepeatable() throws Exception {
        String admin = adminToken();
        MockMultipartFile file = new MockMultipartFile("file", "products.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", excel.template());

        mvc.perform(multipart("/catalog/import/excel").file(file).param("dryRun", "true")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantsCreated").value(2))
                .andExpect(jsonPath("$.errors.length()").value(0));
        Integer before = jdbc.queryForObject(
                "select count(*) from catalog.products where article_code = 'UG-BJ-01'", Integer.class);
        assertThat(before).isZero();

        mvc.perform(multipart("/catalog/import/excel").file(file).param("dryRun", "false")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.productsCreated").value(1))
                .andExpect(jsonPath("$.variantsCreated").value(2));
        mvc.perform(multipart("/catalog/import/excel").file(file).param("dryRun", "false")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.productsCreated").value(0))
                .andExpect(jsonPath("$.variantsCreated").value(0));
    }

    @Test
    void customerPhoneIsNormalisedAndUnique() throws Exception {
        String admin = adminToken();
        String phone = "+92 300 " + (1000000 + SEQ.incrementAndGet());
        mvc.perform(post("/customers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "Hamza", "phone", phone)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").value(phone.replaceAll("\\D", "").replaceFirst("^92", "0")));
        mvc.perform(post("/customers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "Other", "phone", phone)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PHONE_TAKEN"));
    }
}
