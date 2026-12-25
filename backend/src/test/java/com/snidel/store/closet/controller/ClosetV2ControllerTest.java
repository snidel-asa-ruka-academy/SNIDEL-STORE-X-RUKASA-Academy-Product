package com.snidel.store.closet.controller;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.media.CloudinaryMediaService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ClosetV2Controller.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class ClosetV2ControllerTest {

    private static final String UID = "fire-uid-1";
    private static final AuthenticatedUser USER = new AuthenticatedUser(
            7L, UID, "a@snidel.vn", "Anh", "CUSTOMER", false);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JdbcClient jdbcClient;
    @MockitoBean
    private IdentityApi identityApi;
    @MockitoBean
    private CloudinaryMediaService cloudinaryMediaService;
    @MockitoBean
    private Clock clock;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JdbcClient.StatementSpec listSpec(List<ResultSet> rows) {
        JdbcClient.StatementSpec spec = mock(JdbcClient.StatementSpec.class);
        lenient().when(spec.param(anyString(), any())).thenReturn(spec);
        JdbcClient.MappedQuerySpec<Object> mapped = mock(JdbcClient.MappedQuerySpec.class);
        org.mockito.ArgumentCaptor<RowMapper> mapperCaptor =
                org.mockito.ArgumentCaptor.forClass(RowMapper.class);
        when(spec.query(mapperCaptor.capture())).thenReturn(mapped);
        when(mapped.list()).thenAnswer(inv -> {
            RowMapper<Object> mapper = (RowMapper<Object>) mapperCaptor.getValue();
            List<Object> result = new ArrayList<>();
            int index = 0;
            for (ResultSet rs : rows) {
                result.add(mapper.mapRow(rs, index++));
            }
            return result;
        });
        return spec;
    }

    private static JdbcClient.StatementSpec optionalSpec(Optional<BigDecimal> value) {
        JdbcClient.StatementSpec spec = mock(JdbcClient.StatementSpec.class);
        lenient().when(spec.param(anyString(), any())).thenReturn(spec);
        JdbcClient.MappedQuerySpec<BigDecimal> mapped = mock(JdbcClient.MappedQuerySpec.class);
        when(spec.query(BigDecimal.class)).thenReturn(mapped);
        when(mapped.optional()).thenReturn(value);
        return spec;
    }

    private static JdbcClient.StatementSpec updateSpec(int updatedRows) {
        JdbcClient.StatementSpec spec = mock(JdbcClient.StatementSpec.class);
        lenient().when(spec.param(anyString(), any())).thenReturn(spec);
        when(spec.update()).thenReturn(updatedRows);
        return spec;
    }

    @Test
    void listWearStats_withToken_returnsStatsWithCostPerWear() throws Exception {
        when(identityApi.requireActiveUser(UID)).thenReturn(USER);

        ResultSet customRow = mock(ResultSet.class);
        when(customRow.getString("item_source")).thenReturn("CUSTOM");
        when(customRow.getLong("item_ref_id")).thenReturn(5L);
        when(customRow.getInt("wear_count")).thenReturn(4);
        when(customRow.getTimestamp("last_worn_at"))
                .thenReturn(Timestamp.from(Instant.parse("2026-12-20T08:00:00Z")));

        ResultSet purchasedRow = mock(ResultSet.class);
        when(purchasedRow.getString("item_source")).thenReturn("PURCHASED");
        when(purchasedRow.getLong("item_ref_id")).thenReturn(9L);
        when(purchasedRow.getInt("wear_count")).thenReturn(2);
        when(purchasedRow.getTimestamp("last_worn_at")).thenReturn(null);

        JdbcClient.StatementSpec statsSpec = listSpec(List.of(customRow, purchasedRow));
        JdbcClient.StatementSpec customPriceSpec = optionalSpec(Optional.of(new BigDecimal("1200000")));
        JdbcClient.StatementSpec purchasedPriceSpec = optionalSpec(Optional.empty());

        when(jdbcClient.sql(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM closet_wear_stats")) {
                return statsSpec;
            }
            if (sql.contains("FROM order_items")) {
                return purchasedPriceSpec;
            }
            if (sql.contains("FROM closet_items")) {
                return customPriceSpec;
            }
            throw new AssertionError("Unexpected SQL: " + sql);
        });

        mockMvc.perform(get("/api/v1/closet/wear-stats")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].itemSource").value("CUSTOM"))
                .andExpect(jsonPath("$[0].itemRefId").value(5))
                .andExpect(jsonPath("$[0].wearCount").value(4))
                .andExpect(jsonPath("$[0].lastWornAt").value("2026-12-20T08:00:00Z"))
                .andExpect(jsonPath("$[0].costPerWear").value(300000))
                .andExpect(jsonPath("$[1].itemSource").value("PURCHASED"))
                .andExpect(jsonPath("$[1].itemRefId").value(9))
                .andExpect(jsonPath("$[1].wearCount").value(2))
                .andExpect(jsonPath("$[1].lastWornAt").value(nullValue()))
                .andExpect(jsonPath("$[1].costPerWear").value(0));
    }

    @Test
    void listWearStats_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/closet/wear-stats"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateCalendarWorn_existingEntry_returns200AndUpdatedWorn() throws Exception {
        when(identityApi.requireActiveUser(UID)).thenReturn(USER);
        JdbcClient.StatementSpec updateSpec = updateSpec(1);
        when(jdbcClient.sql(anyString())).thenReturn(updateSpec);

        mockMvc.perform(patch("/api/v1/closet/calendar/{id}/worn", 12L)
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"worn\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.worn").value(true));
        verify(updateSpec).param("worn", true);
        verify(updateSpec).param("id", 12L);
        verify(updateSpec).param("uid", 7L);
    }

    @Test
    void updateCalendarWorn_missingEntry_returns404() throws Exception {
        when(identityApi.requireActiveUser(UID)).thenReturn(USER);
        JdbcClient.StatementSpec updateSpec = updateSpec(0);
        when(jdbcClient.sql(anyString())).thenReturn(updateSpec);

        mockMvc.perform(patch("/api/v1/closet/calendar/{id}/worn", 99L)
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"worn\":false}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CALENDAR_ENTRY_NOT_FOUND"));
    }
}
