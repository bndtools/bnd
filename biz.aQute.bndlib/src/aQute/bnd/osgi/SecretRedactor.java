package aQute.bnd.osgi;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Best-effort protection against accidental disclosure in diagnostic output.
 * This is not a security boundary.
 */
public final class SecretRedactor {
	public static final String HIDDEN = "<set-but-hidden>";

	private static final Pattern SENSITIVE = Pattern.compile(
		"(^|[._-])(password|passwd|passphrase|secret|token|credentials?|api[._-]?key|private[._-]?key|storepass|keypass|oauth2[._-]?token|authorization)([._-]|$)");
	private static final Pattern REFERENCE = Pattern.compile("\\$\\{(?:env|system);[A-Za-z_][A-Za-z0-9_.-]*\\}");

	private SecretRedactor() {}

	/** Returns whether a name matches the built-in sensitive-key rules. */
	public static boolean isSensitiveKey(String key) {
		if (key == null) {
			return false;
		}
		String normalized = key.replaceAll("([a-z0-9])([A-Z])", "$1-$2")
			.toLowerCase(Locale.ROOT);
		if (normalized.matches(".*(^|[._-])(?:token[._-]type|password[._-]reset[._-]url)$")) {
			return false;
		}
		return SENSITIVE.matcher(normalized).find();
	}

	/** Returns whether a property is always treated as sensitive. */
	public static boolean isSensitiveProperty(String key) {
		if (key == null) {
			return false;
		}
		return isSensitiveKey(key) || key.equals("-connection-settings") || key.startsWith("-connection-settings.")
			|| key.startsWith("-connection-settings+") || key.equals("-plugin") || key.startsWith("-plugin.")
			|| key.startsWith("-plugin+");
	}

	/** Returns a value safe for best-effort diagnostic display. */
	public static String redactProperty(String key, String value, boolean expanded) {
		if (value == null || value.isEmpty()) {
			return value;
		}
		boolean sensitive = isSensitiveProperty(key) || (isStructuredProperty(key) && isSensitiveExpression(value));
		if (!sensitive) {
			if (value.matches("(?i)https?://.*")) {
				try {
					return redactUrl(new URL(value));
				} catch (MalformedURLException e) {
					return HIDDEN;
				}
			}
			return value;
		}
		if (!expanded && REFERENCE.matcher(value).matches()) {
			return value;
		}
		return HIDDEN;
	}

	private static boolean isStructuredProperty(String key) {
		if (key == null) {
			return false;
		}
		return key.equals("-runproperties") || key.startsWith("-runproperties.") || key.startsWith("-runproperties+")
			|| key.equals("-runvm") || key.startsWith("-runvm.") || key.startsWith("-runvm+")
			|| key.equals("-sign") || key.startsWith("-sign.") || key.startsWith("-sign+");
	}

	/** Hides known authentication and cookie header values. */
	public static String redactHeader(String name, String value) {
		if (name == null) {
			return value;
		}
		return isSensitiveKey(name) || name.equalsIgnoreCase("cookie") || name.equalsIgnoreCase("set-cookie")
			|| name.equalsIgnoreCase("x-api-key") ? HIDDEN : value;
	}

	/** Hides URL userinfo, query and fragment for diagnostic display. */
	public static String redactUrl(URL url) {
		if (url == null) {
			return null;
		}
		String authority = url.getAuthority();
		if (authority != null) {
			int userInfo = authority.lastIndexOf('@');
			if (userInfo >= 0) {
				authority = HIDDEN + "@" + authority.substring(userInfo + 1);
			}
		}
		return url.getProtocol() + ":" + (authority == null ? "" : "//" + authority) + url.getPath()
			+ (url.getQuery() == null ? "" : "?" + HIDDEN) + (url.getRef() == null ? "" : "#" + HIDDEN);
	}

	/** Hides URI userinfo, query and fragment for diagnostic display. */
	public static String redactUri(URI uri) {
		if (uri == null) {
			return null;
		}
		if (uri.isOpaque()) {
			return HIDDEN;
		}
		String authority = uri.getRawAuthority();
		if (authority != null) {
			int userInfo = authority.lastIndexOf('@');
			if (userInfo >= 0) {
				authority = HIDDEN + "@" + authority.substring(userInfo + 1);
			}
		}
		return (uri.getScheme() == null ? "" : uri.getScheme() + ":")
			+ (authority == null ? "" : "//" + authority) + (uri.getRawPath() == null ? "" : uri.getRawPath())
			+ (uri.getRawQuery() == null ? "" : "?" + HIDDEN)
			+ (uri.getRawFragment() == null ? "" : "#" + HIDDEN);
	}

	/** Checks an expression for names covered by the sensitive-key rules. */
	public static boolean isSensitiveExpression(String expression) {
		if (expression == null) {
			return false;
		}
		for (String part : expression.split("[;${}\\s=,:]+")) {
			if (part.startsWith("-D")) {
				part = part.substring(2);
			}
			if (isSensitiveKey(part)) {
				return true;
			}
		}
		return false;
	}

	/** Hides diagnostic details that appear to contain sensitive names. */
	public static String redactDiagnostic(String message) {
		return isSensitiveExpression(message) ? "Diagnostic details hidden because they may contain secrets" : message;
	}
}
