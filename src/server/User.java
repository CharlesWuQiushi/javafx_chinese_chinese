package server;

import javax.crypto.spec.PBEKeySpec;
import javax.crypto.SecretKeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.spec.InvalidKeySpecException;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.Base64;
import java.util.Arrays;

public class User {
	protected String username;
	protected UUID userID;
	protected byte[] derivedKey;
	protected byte[] salt;
	protected String token;

	public static final int USERNAME_MIN_LENGTH = 3;
	public static final int USERNAME_MAX_LENGTH = 20;
	public static final int PASSWORD_MIN_LENGTH = 6;
	public static final int PASSWORD_MAX_LENGTH = 64;

	public boolean isGuest () {
		return username.length() >= 6 && username.substring(0, 6).equals("guest_");
	}

	public enum UsernameValidationResult {
		VALID ("用户名有效"),
		INVALID_LENGTH ("用户名长度需在 " + USERNAME_MIN_LENGTH + " 到 " + USERNAME_MAX_LENGTH + " 之间"),
		INVALID_CHARACTERS ("用户名只允许包含字母、数字、下划线和短横线");

		public String prompt;

		UsernameValidationResult(String prompt) {
			this.prompt = prompt;
		}
	};
	public enum PasswordValidationResult {
		VALID ("密码有效"),
		INVALID_LENGTH ("密码长度需在 " + PASSWORD_MIN_LENGTH + " 到 " + PASSWORD_MAX_LENGTH + " 之间"),
		INVALID_CHARACTERS ("密码不能包含特殊字符"),
		MISSING_PARTS ("密码需包含大写字母、小写字母和数字");

		public String prompt;

		PasswordValidationResult(String prompt) {
			this.prompt = prompt;
		}
	};

	private static final SecureRandom secureRandom = new SecureRandom();
	private static final Base64.Encoder base64Encoder = Base64.getUrlEncoder();

	public static UsernameValidationResult isValidUsername(String username) {
		int len = username.length();
		if (!(len >= USERNAME_MIN_LENGTH && len <= USERNAME_MAX_LENGTH))
			return UsernameValidationResult.INVALID_LENGTH;
		for (char c : username.toCharArray()) {
			if (!Character.isLetterOrDigit(c) && c != '_' && c != '-')
				return UsernameValidationResult.INVALID_CHARACTERS;
		}
		return UsernameValidationResult.VALID;
	}

	// Acceptable special characters: !@#$%^&*()_+-=[]{}|;':",./<>?`~
	private static final String SPECIAL_CHARS = "!@#$%^&*()_+-=[]{}|;':\",./<>?`~";

	public static PasswordValidationResult isValidPassword(String password) {
		int len = password.length();
		if (!(len >= PASSWORD_MIN_LENGTH && len <= PASSWORD_MAX_LENGTH))
			return PasswordValidationResult.INVALID_LENGTH;
		
		boolean hasUpper = false;
		boolean hasLower = false;
		boolean hasDigit = false;

		for (char c : password.toCharArray()) {
			if (Character.isUpperCase(c)) hasUpper = true;
			else if (Character.isLowerCase(c)) hasLower = true;
			else if (Character.isDigit(c)) hasDigit = true;
			else if (SPECIAL_CHARS.contains(c + ""));
			else return PasswordValidationResult.INVALID_CHARACTERS;
		}
		if (!hasUpper || !hasLower || !hasDigit)
			return PasswordValidationResult.MISSING_PARTS;
		
		return PasswordValidationResult.VALID;
	}

	public static String generateToken() {
		byte[] randomBytes = new byte[24];
		secureRandom.nextBytes(randomBytes);
		return base64Encoder.encodeToString(randomBytes);
	}
	public static void EncryptPassword(String password, byte[] salt, byte[] derivedKey)
		throws NoSuchAlgorithmException, InvalidKeySpecException {
		PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 256);
		SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
		byte[] hash = skf.generateSecret(spec).getEncoded();
		System.arraycopy(hash, 0, derivedKey, 0, hash.length);
	}
	public UUID getUserID() {
		return userID;
	}
	
	public User() {}

	public User (String username, String password) {
		if (isValidUsername(username) != UsernameValidationResult.VALID) {
			throw new IllegalArgumentException("Invalid username");
		} else if (isValidPassword(password) != PasswordValidationResult.VALID) {
			throw new IllegalArgumentException("Invalid password");
		}
		this.username = username;
		this.userID = UUID.randomUUID();
		salt = new byte[16];
		secureRandom.nextBytes(salt);
		derivedKey = new byte[32];
		try {
			EncryptPassword(password, salt, derivedKey);
		} catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
			e.printStackTrace();
		}
	}
	public Object verify (String password) {
		byte[] testDerivedKey = new byte[32];
		try {
			EncryptPassword(password, salt, testDerivedKey);
		} catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
			e.printStackTrace();
			return false;
		}
		if (Arrays.equals(derivedKey, testDerivedKey)) {
			token = generateToken();
			return token;
		} else return false;
	}
}