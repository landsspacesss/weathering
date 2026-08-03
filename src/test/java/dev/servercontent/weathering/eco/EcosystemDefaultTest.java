package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EcosystemDefaultTest {
	@Test
	void defaultResourceParsesAndValidates() throws Exception {
		String json;
		try (InputStream in = getClass().getResourceAsStream("/weathering/ecosystem-default.json")) {
			assertNotNull(in, "默认生态配置资源缺失");
			json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		EcoSpec spec = EcoSpec.fromJson(json);
		List<String> errors = EcoConfig.validate(spec);
		assertTrue(errors.isEmpty(), "默认生态配置校验失败: " + errors);
	}
}
