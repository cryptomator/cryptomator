package org.cryptomator.ui.keyloading.hub;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;

// needs to be accessible by JSON decoder
@JsonIgnoreProperties(ignoreUnknown = true)
public class HubConfig {

	public String clientId;
	public String authEndpoint;
	public String tokenEndpoint;
	public String authSuccessUrl;
	public String authErrorUrl;
	public @Nullable String apiBaseUrl;
	@Deprecated // use apiBaseUrl + "/devices/"
	public String devicesResourceUrl;

	/**
	 * A collection of functions to construct URIs related to this Hub instance.
	 */
	@JsonIgnore
	public final URIProcessors URIs = new URIProcessors();

	/**
	 * Get the URI pointing to the <code>/api/</code> base resource.
	 *
	 * @return <code>/api/</code> URI
	 * @apiNote URI is guaranteed to end on <code>/</code>
	 * @see #URIs
	 */
	public URI getApiBaseUrl() {
		if (apiBaseUrl != null) {
			// make sure to end on "/":
			return URI.create(apiBaseUrl + "/").normalize();
		} else { // legacy approach
			assert devicesResourceUrl != null;
			// make sure to end on "/":
			return URI.create(devicesResourceUrl + "/..").normalize();
		}
	}

	/**
	 * Checks whether this config can be used to load a key from a Hub instance.
	 *
	 * @return <code>true</code> if all required fields are present and all URLs are parsable http(s) URLs with a host
	 */
	public boolean isValid() {
		return clientId != null //
				&& isHttpUrl(authEndpoint) && isHttpUrl(tokenEndpoint) && isHttpUrl(authSuccessUrl) && isHttpUrl(authErrorUrl) //
				&& (apiBaseUrl != null || devicesResourceUrl != null) //
				&& (apiBaseUrl == null || isHttpUrl(apiBaseUrl)) //
				&& (devicesResourceUrl == null || isHttpUrl(devicesResourceUrl));
	}

	private static boolean isHttpUrl(@Nullable String url) {
		if (url == null) {
			return false;
		}
		try {
			var uri = new URI(url);
			return uri.getHost() != null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
		} catch (URISyntaxException e) {
			return false;
		}
	}

	public URI getWebappBaseUrl() {
		return getApiBaseUrl().resolve("../app/");
	}

	public class URIProcessors {

		public final URIProcessor API = this::fromApiEndpoint;

		/**
		 * Resolves paths relative to the <code>/api/</code> endpoint of this Hub instance.
		 */
		public URI fromApiEndpoint(String path) {
			var relPath = path.startsWith("/") ? path.substring(1) : path;
			return getApiBaseUrl().resolve(relPath);
		}
	}

	@FunctionalInterface
	public interface URIProcessor {

		URI resolve(String path);
	}
}
