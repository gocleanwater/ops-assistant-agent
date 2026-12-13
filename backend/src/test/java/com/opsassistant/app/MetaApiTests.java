package com.opsassistant.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class MetaApiTests {

	static final String VISITOR = "11111111-1111-1111-1111-111111111111";

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	@Test
	void metaMatchesApiShape() throws Exception {
		String body = mvc.perform(get("/api/v1/meta").header("X-Visitor-Id", VISITOR))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.demoDate").value("2026-12-04"))
				.andExpect(jsonPath("$.windowDays").value(14))
				.andExpect(jsonPath("$.banner").value("앱 리뷰만 실제 데이터이고, 문의·업데이트 내용·업무 매뉴얼은 데모용 가상 데이터입니다. "
						+ "실제 ENSAPIA의 기록이나 규정이 아닙니다."))
				.andExpect(jsonPath("$.apps.length()").value(2))
				.andExpect(jsonPath("$.apps[0].packageId").value("jp.cocone.livly"))
				.andExpect(jsonPath("$.apps[0].nameKo").value("리블리 아일랜드"))
				.andExpect(jsonPath("$.apps[0].nameJa").value("リヴリーアイランド"))
				.andExpect(jsonPath("$.apps[0].processed").value(true))
				.andExpect(jsonPath("$.apps[1].packageId").value("jp.cocone.pokecolo"))
				.andExpect(jsonPath("$.apps[1].processed").value(false))
				.andExpect(jsonPath("$.rejectReasons.length()").value(5))
				.andExpect(jsonPath("$.rejectReasons[0].code").value("WRONG_ISSUE"))
				.andExpect(jsonPath("$.rejectReasons[0].label").value("이슈가 다름"))
				.andExpect(jsonPath("$.rejectReasons[1].code").value("INSUFFICIENT_EVIDENCE"))
				.andExpect(jsonPath("$.rejectReasons[1].label").value("근거 부족"))
				.andExpect(jsonPath("$.rejectReasons[2].code").value("WRONG_CONTENT"))
				.andExpect(jsonPath("$.rejectReasons[2].label").value("내용이 틀림"))
				.andExpect(jsonPath("$.rejectReasons[3].code").value("NOT_NEEDED"))
				.andExpect(jsonPath("$.rejectReasons[3].label").value("필요 없음"))
				.andExpect(jsonPath("$.rejectReasons[4].code").value("OTHER"))
				.andExpect(jsonPath("$.rejectReasons[4].label").value("기타"))
				.andReturn().getResponse().getContentAsString();

		JsonNode root = JsonMapper.builder().build().readTree(body);
		assertThat(Set.copyOf(root.propertyNames()))
				.isEqualTo(Set.of("demoDate", "banner", "windowDays", "apps", "rejectReasons"));
		assertThat(Set.copyOf(root.get("apps").get(0).propertyNames()))
				.isEqualTo(Set.of("packageId", "nameKo", "nameJa", "processed"));
		assertThat(Set.copyOf(root.get("rejectReasons").get(0).propertyNames())).isEqualTo(Set.of("code", "label"));
	}

	@Test
	void metaRequiresVisitorId() throws Exception {
		mvc.perform(get("/api/v1/meta"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
	}
}
