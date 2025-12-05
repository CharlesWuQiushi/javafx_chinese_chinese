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

	private static final SecureRandom secureRandom = new SecureRandom();
	private static final Base64.Encoder base64Encoder = Base64.getUrlEncoder();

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

	/**
	 * 无参构造函数（用于从数据库恢复）
	 */
	User() {
	}

	public User (String username, String password) {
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