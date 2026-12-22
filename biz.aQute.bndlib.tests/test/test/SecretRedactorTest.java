package test;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URL;

import org.junit.jupiter.api.Test;

import aQute.bnd.osgi.SecretRedactor;
import aQute.bnd.url.BasicAuthentication;
import aQute.bnd.url.BearerAuthentication;

class SecretRedactorTest {
	@Test
	void hidesSensitivePropertiesAndInstructions() {
		assertThat(SecretRedactor.redactProperty("repo.password", "secret-value", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("apiToken", "secret-value", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("-plugin.extra", "class;.password=secret-value", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("-connection-settings+", "bad;password=secret-value", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("-runvm", "-Xmx1g -Drepo.password=secret-value", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("-runproperties", "repo.token=secret-value", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("-runvm", "-Xmx1g", true)).isEqualTo("-Xmx1g");
		assertThat(SecretRedactor.redactProperty("tokenizer", "visible", true)).isEqualTo("visible");
		assertThat(SecretRedactor.redactProperty("auth.tokenType", "Bearer", true)).isEqualTo("Bearer");
		assertThat(SecretRedactor.redactProperty("passwordResetUrl", "https://example.org/reset", true))
			.isEqualTo("https://example.org/reset");
		assertThat(SecretRedactor.redactProperty("repository.url",
			"https://user:secret-value@example.org/path?token=secret-value", true)).doesNotContain("secret-value");
		assertThat(SecretRedactor.redactProperty("repo.token", "${env;TEST_TOKEN}", false))
			.isEqualTo("${env;TEST_TOKEN}");
		assertThat(SecretRedactor.redactProperty("repo.token", "${env;TEST_TOKEN}", true))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactProperty("repo.token", "", true)).isEmpty();
	}

	@Test
	void hidesHeadersUrlsAndAuthenticationDescriptions() throws Exception {
		assertThat(SecretRedactor.redactHeader("Authorization", "Bearer secret-value"))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactHeader("Cookie", "session=secret-value"))
			.isEqualTo(SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactHeader("Accept", "application/json")).isEqualTo("application/json");
		assertThat(SecretRedactor.redactUrl(new URL("https://user:secret-value@example.org/path?token=secret-value")))
			.doesNotContain("secret-value", "user").contains("example.org/path", SecretRedactor.HIDDEN);
		assertThat(SecretRedactor.redactUri(URI.create("https://user:secret-value@example.org/path?token=secret-value")))
			.doesNotContain("secret-value", "user").contains("example.org/path", SecretRedactor.HIDDEN);
		assertThat(new BearerAuthentication("secret-value", null).toString()).doesNotContain("secret-value");
		assertThat(new BasicAuthentication("user", "secret-value", null).toString()).contains(SecretRedactor.HIDDEN);
	}
}
