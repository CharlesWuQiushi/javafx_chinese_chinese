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

	private static final SecureRandom secureRandom = new SecureRandom();
	private static final Base64.Encoder base64Encoder = Base64.getUrlEncoder();

	public boolean isValidUsername() {
		return isValidUsername(username);
	}
	public static boolean isValidUsername(String username) {
		int len = username.length();
		if (!(len >= USERNAME_MIN_LENGTH && len <= USERNAME_MAX_LENGTH))
			return false;
		for (char c : username.toCharArray()) {
			if (!Character.isLetterOrDigit(c) && c != '_' && c != '-')
				return false;
		}
		return true;
	}

	// Acceptable special characters: !@#$%^&*()_+-=[]{}|;':",./<>?`~
	private static final String SPECIAL_CHARS = "!@#$%^&*()_+-=[]{}|;':\",./<>?`~";

	public static boolean isValidPassword(String password) {
		int len = password.length();
		if (!(len >= PASSWORD_MIN_LENGTH && len <= PASSWORD_MAX_LENGTH))
			return false;
		
		boolean hasUpper = false;
		boolean hasLower = false;
		boolean hasDigit = false;

		for (char c : password.toCharArray()) {
			if (Character.isUpperCase(c)) hasUpper = true;
			else if (Character.isLowerCase(c)) hasLower = true;
			else if (Character.isDigit(c)) hasDigit = true;
			else if (SPECIAL_CHARS.indexOf(c) >= 0);
			else return false; // Invalid character
		}
		
		return hasUpper && hasLower && hasDigit;
	}

	public static String generateToken() {
		byte[] randomBytes = new byte[24];
		secureRandom.nextBytes(randomBytes);
		return base64Encoder.encodeToString(randomBytes);
	}
	public static void EncryptPassword(String password, byte[] salt, byte[] derivedKey) throws NoSuchAlgorithmException, InvalidKeySpecException {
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
		if (!isValidUsername(username)) {
			throw new IllegalArgumentException("Invalid username");
		}
		if (!isValidPassword(password)) {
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