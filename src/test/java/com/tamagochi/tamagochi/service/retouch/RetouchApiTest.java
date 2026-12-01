package com.tamagochi.tamagochi.service.retouch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.TowerLunchTestSupport;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 그림 보강하기 API 연결: 기본 설정의 앱(스위치 켬, S3 꺼짐)을 다른 테스트와 같이 쓴다 (앱을 새로 띄우지 않는다).
 * S3 가 꺼져 있으면 서버에 그림이 없다: 받기는 editable=false · NO_IMAGE, 저장은 400 RETOUCH_NO_IMAGE. 계산 · 검사는 RetouchServiceTest
 */
class RetouchApiTest extends TowerLunchTestSupport {

    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private static JsonNode body(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    @DisplayName("내 끄적이만 (남의 것은 403), 서버에 그림이 없으면 NO_IMAGE, 저장 · 되돌리기는 RETOUCH_NO_IMAGE, 모르는 모습은 RETOUCH_BAD_STAGE")
    void wiring() throws Exception {
        User user = userService.createUser("toss_rt_" + System.nanoTime(), "rt");
        tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD).hunger(30).strength(60).build());
        String bearer = "Bearer " + tokens.issue(user.getTossUserId());
        User other = userService.createUser("toss_rt_o_" + System.nanoTime(), "o");

        mvc.perform(get("/api/tamagotchi/retouch/child/" + other.getTossUserId()).header("Authorization", bearer)).andExpect(status().isForbidden());

        JsonNode v = body(mvc.perform(get("/api/tamagotchi/retouch/child/" + user.getTossUserId()).header("Authorization", bearer)).andExpect(status().isOk()));
        assertThat(v.get("editable").asBoolean()).isFalse();
        assertThat(v.get("reason").asText()).isEqualTo("NO_IMAGE");
        assertThat(v.get("maxChanges").asInt()).isEqualTo(40);

        String save = "{\"tossUserId\":\"" + user.getTossUserId() + "\",\"stage\":\"child\",\"changes\":[{\"x\":1,\"y\":2,\"color\":null}]}";
        JsonNode e = body(mvc.perform(post("/api/tamagotchi/retouch/save").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(save))
                .andExpect(status().isBadRequest()));
        assertThat(e.get("code").asText()).isEqualTo("RETOUCH_NO_IMAGE");

        String bad = "{\"tossUserId\":\"" + user.getTossUserId() + "\",\"stage\":\"egg\"}";
        e = body(mvc.perform(post("/api/tamagotchi/retouch/revert").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isBadRequest()));
        assertThat(e.get("code").asText()).isEqualTo("RETOUCH_BAD_STAGE");

        String others = "{\"tossUserId\":\"" + other.getTossUserId() + "\",\"stage\":\"child\"}";
        mvc.perform(post("/api/tamagotchi/retouch/revert").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(others))
                .andExpect(status().isForbidden());
    }
}
