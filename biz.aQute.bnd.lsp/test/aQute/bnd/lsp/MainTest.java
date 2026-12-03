package aQute.bnd.lsp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

public class MainTest {

	@Test
	public void configureXmlEntityLimitsSetsDefaultsAndPreservesExplicitValues() {
		Map<String, String> previous = new LinkedHashMap<>();
		for (String property : Main.XML_ENTITY_LIMIT_PROPERTIES) {
			previous.put(property, System.getProperty(property));
			System.clearProperty(property);
		}
		try {
			System.setProperty("jdk.xml.maxGeneralEntitySizeLimit", "500000");

			Main.configureXmlEntityLimits();

			assertThat(System.getProperty("jdk.xml.maxGeneralEntitySizeLimit")).isEqualTo("500000");
			assertThat(System.getProperty("jdk.xml.totalEntitySizeLimit")).isEqualTo("0");
			assertThat(System.getProperty("jdk.xml.entityExpansionLimit")).isEqualTo("0");
		} finally {
			previous.forEach((property, value) -> {
				if (value == null) {
					System.clearProperty(property);
				} else {
					System.setProperty(property, value);
				}
			});
		}
	}
}
