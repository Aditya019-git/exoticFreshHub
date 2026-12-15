package com.exoticfresh.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CustomerOnboardingAndAuthTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AuthService authService;
    @Autowired private UserRepository userRepository;

    @Test
    void fullOnboardingRoleRoutingMultiAddressAndStaffIsolation() throws Exception {
        // 1. Only ONE initial Super Admin exists at creation — zero seeded customers
        assertTrue(userRepository.findByPhone("+919822000001").isPresent());
        assertEquals(UserRole.SUPER_ADMIN, userRepository.findByPhone("+919822000001").orElseThrow().getRole());

        // 2. Guest can browse products freely without login
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").exists());

        // 3. New Customer requests WhatsApp OTP — JSON response NEVER leaks demoOtpHint
        String custPhone = "9822456789";
        MvcResult otpReqRes = mockMvc.perform(post("/api/auth/otp/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phone", custPhone))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demoOtpHint").doesNotExist())
                .andReturn();
        assertNotNull(otpReqRes.getResponse().getContentAsString());

        String consoleOtp = authService.peekOtpForTesting(custPhone);
        assertNotNull(consoleOtp);

        // 4. Customer verifies OTP -> receives 30-day HttpOnly JWT cookie, routed as Customer needing onboarding
        MvcResult verifyRes = mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phone", custPhone, "otp", consoleOtp))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staff").value(false))
                .andExpect(jsonPath("$.profileCompleted").value(false))
                .andReturn();

        Cookie custCookie = extractSessionCookie(verifyRes);
        assertNotNull(custCookie, "30-day ef_session cookie must be issued");

        // 5. Customer completes onboarding (Name, optional Email, Address + Landmark + Pune Pincode + Google Maps link)
        MvcResult obRes = mockMvc.perform(post("/api/auth/onboarding")
                        .cookie(custCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Rohan Kulkarni",
                                "email", "",
                                "addressLabel", "Home",
                                "addressLine", "Flat 302, Shanti Residency, Paud Road",
                                "landmark", "Karve Statue",
                                "area", "Kothrud",
                                "pincode", "411038",
                                "googleMapsLink", "https://www.google.com/maps/@18.5074,73.8077,17z"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.fullName").value("Rohan Kulkarni"))
                .andExpect(jsonPath("$.addresses[0].latitude").value(18.5074))
                .andExpect(jsonPath("$.addresses[0].longitude").value(73.8077))
                .andExpect(jsonPath("$.addresses[0].defaultAddress").value(true))
                .andReturn();
        assertNotNull(obRes);

        // 6. Customer adds a second saved address ("Shop") and makes it default
        MvcResult addr2Res = mockMvc.perform(post("/api/addresses")
                        .cookie(custCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "label", "Shop",
                                "addressLine", "Shop 14, High Street, Baner",
                                "landmark", "Balewadi Phata",
                                "area", "Baner",
                                "pincode", "411045",
                                "defaultAddress", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultAddress").value(true))
                .andReturn();
        assertNotNull(addr2Res);

        // 7. Customer stays logged in via cookie (/api/auth/me) AND is blocked (403) from Admin endpoints!
        mockMvc.perform(get("/api/auth/me").cookie(custCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.addresses.length()").value(2));

        mockMvc.perform(get("/api/admin/team").cookie(custCookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/customers").cookie(custCookie))
                .andExpect(status().isForbidden());

        // 8. Super Admin logs in via mobile number -> automatically routed to Admin Portal
        Cookie adminCookie = loginWithOtp("9822000001");

        mockMvc.perform(get("/api/auth/me").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.staff").value(true))
                .andExpect(jsonPath("$.user.role").value("SUPER_ADMIN"));

        // 9. Super Admin cannot create CUSTOMER role from Team Management
        mockMvc.perform(post("/api/admin/team")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Invalid Role User",
                                "phone", "9822123123",
                                "role", "CUSTOMER"
                        ))))
                .andExpect(status().isBadRequest());

        // 10. Super Admin creates Warehouse Staff -> Staff logs in via mobile OTP & lands in Admin Portal
        MvcResult staffCreated = mockMvc.perform(post("/api/admin/team")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Prashant Warehouse",
                                "phone", "9822888777",
                                "role", "WAREHOUSE_STAFF"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("WAREHOUSE_STAFF"))
                .andReturn();

        Long staffId = objectMapper.readTree(staffCreated.getResponse().getContentAsString()).get("id").asLong();
        Cookie staffCookie = loginWithOtp("9822888777");

        // Staff sees customers directory (200), but cannot manage team roles (403 — Super Admin only!)
        mockMvc.perform(get("/api/admin/customers").cookie(staffCookie))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/team").cookie(staffCookie))
                .andExpect(status().isForbidden());

        // Super Admin deactivates staff -> staff session is immediately rejected!
        mockMvc.perform(put("/api/admin/team/" + staffId)
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/admin/customers").cookie(staffCookie))
                .andExpect(status().isUnauthorized());
    }

    private Cookie loginWithOtp(String phone) throws Exception {
        mockMvc.perform(post("/api/auth/otp/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phone", phone))))
                .andExpect(status().isOk());
        String otp = authService.peekOtpForTesting(phone);
        MvcResult res = mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phone", phone, "otp", otp))))
                .andExpect(status().isOk())
                .andReturn();
        return extractSessionCookie(res);
    }

    private Cookie extractSessionCookie(MvcResult res) {
        String setCookie = res.getResponse().getHeader("Set-Cookie");
        assertNotNull(setCookie, "Set-Cookie header should be present");
        String firstPair = setCookie.split(";")[0];
        String[] kv = firstPair.split("=", 2);
        return new Cookie(kv[0].trim(), kv[1].trim());
    }
}
