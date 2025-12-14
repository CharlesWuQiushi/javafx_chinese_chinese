package ui;

import core.PieceOnSide;
import core.Side;
import javafx.scene.image.Image;

import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ResourcesManager {

	public static final Image ADVISOR_RED = load("pieces/a_r.png");
	public static final Image ADVISOR_BLACK = load("pieces/a_b.png");

	public static final Image CANNON_RED = load("pieces/c_r.png");
	public static final Image CANNON_BLACK = load("pieces/c_b.png");

	public static final Image CHARIOT_RED = load("pieces/r_r.png");
	public static final Image CHARIOT_BLACK = load("pieces/r_b.png");

	public static final Image ELEPHANT_RED = load("pieces/b_r.png");
	public static final Image ELEPHANT_BLACK = load("pieces/b_b.png");

	public static final Image GENERAL_RED = load("pieces/k_r.png");
	public static final Image GENERAL_BLACK = load("pieces/k_b.png");

	public static final Image HORSE_RED = load("pieces/n_r.png");
	public static final Image HORSE_BLACK = load("pieces/n_b.png");

	public static final Image SOLDIER_RED = load("pieces/p_r.png");
	public static final Image SOLDIER_BLACK = load("pieces/p_b.png");

	public static final Image CHESSBOARD_BG = load("board_new.png");

	private static final Map<String, Image> cache = new ConcurrentHashMap<>();

	private static Image load(String fileName) {
		String path = "/ui/resources/img/" + fileName;
		URL url = ResourcesManager.class.getResource(path);
		if (url == null) {
			System.err.println("[ResourcesManager] Resource not found: " + path);
			return null;
		}
		return new Image(url.toString());
	}

	public static Image getImage(PieceOnSide pos) {
		if (pos == null) return null;
		String type = pos.getPieceTypeName(); // e.g. "Advisor"
		Side side = pos.getSide();
		String key = type + "_" + side.name();

		return cache.computeIfAbsent(key, k -> {
			switch (type) {
				case "Advisor": return side == Side.RED ? ADVISOR_RED : ADVISOR_BLACK;
				case "Cannon": return side == Side.RED ? CANNON_RED : CANNON_BLACK;
				case "Chariot": return side == Side.RED ? CHARIOT_RED : CHARIOT_BLACK;
				case "Elephant": return side == Side.RED ? ELEPHANT_RED : ELEPHANT_BLACK;
				case "General": return side == Side.RED ? GENERAL_RED : GENERAL_BLACK;
				case "Horse": return side == Side.RED ? HORSE_RED : HORSE_BLACK;
				case "Soldier": return side == Side.RED ? SOLDIER_RED : SOLDIER_BLACK;
				default:
					System.err.println("[ResourcesManager] Unknown piece type: " + type);
					return null;
			}
		});
	}
}
