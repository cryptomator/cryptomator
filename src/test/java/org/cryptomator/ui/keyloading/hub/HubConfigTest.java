package org.cryptomator.ui.keyloading.hub;

import com.auth0.jwt.JWT;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

public class HubConfigTest {

	@Test
	@DisplayName("can parse JWT with unknown fields in header claim \"hub\"")
	public void testParseJWTWithUnknownFields() {
		var jwt = JWT.decode("eyJraWQiOiIxMjMiLCJ0eXAiOiJqd3QiLCJhbGciOiJIUzI1NiIsImh1YiI6eyJ1bmtub3duRmllbGQiOjQyLCJjbGllbnRJZCI6ImNyeXB0b21hdG9yIn19.eyJqdGkiOiI0NTYifQ.e1CStFf5fdh9ofX_6O8_LfbHfHEJZqUpuYNWz9xZp0I");
		var claim = jwt.getHeaderClaim("hub");
		var hubConfig = Assertions.assertDoesNotThrow(() -> claim.as(HubConfig.class));
		Assertions.assertEquals("cryptomator", hubConfig.clientId);
	}

	@Test
	@DisplayName("config with all fields is valid")
	public void testIsValid() {
		var hubConfig = createValidHubConfig();

		Assertions.assertTrue(hubConfig.isValid());
	}

	@Test
	@DisplayName("legacy config with devicesResourceUrl instead of apiBaseUrl is valid")
	public void testIsValidLegacy() {
		var hubConfig = createValidHubConfig();
		hubConfig.apiBaseUrl = null;
		hubConfig.devicesResourceUrl = "https://hub.example.com/api/devices";

		Assertions.assertTrue(hubConfig.isValid());
	}

	@Test
	@DisplayName("config without clientId is invalid")
	public void testIsInvalidWithoutClientId() {
		var hubConfig = createValidHubConfig();
		hubConfig.clientId = null;

		Assertions.assertFalse(hubConfig.isValid());
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"https://auth example.com/authorize", "x-custom://auth.example.com/authorize", "https:///authorize"})
	@DisplayName("config with missing, unparsable, non-http(s) or hostless required URL is invalid")
	public void testIsInvalidWithBadAuthEndpoint(String authEndpoint) {
		var hubConfig = createValidHubConfig();
		hubConfig.authEndpoint = authEndpoint;

		Assertions.assertFalse(hubConfig.isValid());
	}

	@Test
	@DisplayName("config without apiBaseUrl and devicesResourceUrl is invalid")
	public void testIsInvalidWithoutApiBaseUrl() {
		var hubConfig = createValidHubConfig();
		hubConfig.apiBaseUrl = null;

		Assertions.assertFalse(hubConfig.isValid());
	}

	@Test
	@DisplayName("config with non-http(s) apiBaseUrl is invalid")
	public void testIsInvalidWithBadApiBaseUrl() {
		var hubConfig = createValidHubConfig();
		hubConfig.apiBaseUrl = "file://hub.example.com/api";

		Assertions.assertFalse(hubConfig.isValid());
	}

	private static HubConfig createValidHubConfig() {
		var hubConfig = new HubConfig();
		hubConfig.clientId = "cryptomator";
		hubConfig.authEndpoint = "https://auth.example.com/authorize";
		hubConfig.tokenEndpoint = "https://auth.example.com/token";
		hubConfig.authSuccessUrl = "https://hub.example.com/app/unlock-success";
		hubConfig.authErrorUrl = "https://hub.example.com/app/unlock-error";
		hubConfig.apiBaseUrl = "https://hub.example.com/api";
		return hubConfig;
	}

}