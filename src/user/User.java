package user;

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
	protected String nickname;
	protected UUID uuid;
	protected byte[] derivedKey;
	protected byte[] salt;

	private static final SecureRandom secureRandom = new SecureRandom();
	private static final Base64.Encoder base64Encoder = Base64.getUrlEncoder();

	public static String generateNewToken() {
		byte[] randomBytes = new byte[24];
		secureRandom.nextBytes(randomBytes);
		return base64Encoder.encodeToString(randomBytes);
	}

	public User (String username, String nickname, String password) {
		this.username = username;
		this.nickname = nickname;
		this.uuid = UUID.randomUUID();
		try {
			SecureRandom random = new SecureRandom();
			salt = new byte[16];
			random.nextBytes(salt);
			PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 128);
			SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
			derivedKey = skf.generateSecret(spec).getEncoded();
		} catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
			e.printStackTrace();
		}
	}
}