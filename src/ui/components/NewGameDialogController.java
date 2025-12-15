package ui.components;

import core.FENCode;
import javafx.fxml.FXML;
import javafx.scene.control.*;

public class NewGameDialogController {

    public interface ValidFenListener {
        void onValidFen(String fen);
    }

    private ValidFenListener onValidFenChanged;

    @FXML private ToggleGroup sideGroup;
    @FXML private RadioButton rbRed;
    @FXML private RadioButton rbBlack;

    @FXML private ToggleGroup firstMoveGroup;
    @FXML private RadioButton rbRedFirst;
    @FXML private RadioButton rbBlackFirst;

    @FXML private TextArea fenTextArea;
    @FXML private Label fenStatusLabel;

    @FXML private CheckBox timedCheck;
    @FXML private Spinner<Integer> durationPerSideSpinner;
    @FXML private Spinner<Integer> durationPerMoveSpinner;

    @FXML
    private void initialize() {
        if (rbRed != null) rbRed.setSelected(true);
        if (rbRedFirst != null) rbRedFirst.setSelected(true); // 默认红方先手

        if (durationPerSideSpinner != null) {
            durationPerSideSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(60, 60 * 60, 300, 60));
            durationPerSideSpinner.setEditable(true);
        }
        if (durationPerMoveSpinner != null) {
            durationPerMoveSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(10, 60 * 10, 120, 10));
            durationPerMoveSpinner.setEditable(true);
        }

        if (timedCheck != null) {
            timedCheck.selectedProperty().addListener((o, oldV, newV) -> updateTimedEnabled());
        }
        updateTimedEnabled();

        if (fenTextArea != null) {
            fenTextArea.textProperty().addListener((o, oldV, newV) -> validateFen());
        }
        validateFen();
    }

    private void updateTimedEnabled() {
        boolean timed = timedCheck != null && timedCheck.isSelected();
        if (durationPerSideSpinner != null) durationPerSideSpinner.setDisable(!timed);
        if (durationPerMoveSpinner != null) durationPerMoveSpinner.setDisable(!timed);
    }

    private void validateFen() {
        if (fenStatusLabel == null) return;
        String fen = fenTextArea != null ? fenTextArea.getText() : "";
        if (fen == null || fen.isBlank()) {
            fenStatusLabel.setText("FEN:（空）将使用默认开局");
            if (onValidFenChanged != null) onValidFenChanged.onValidFen(null);
            return;
        }
        try {
            new FENCode(fen);
            fenStatusLabel.setText("FEN: OK");

            if (onValidFenChanged != null) onValidFenChanged.onValidFen(fen.trim());
        } catch (Exception e) {
            fenStatusLabel.setText("FEN: 无法解析");
        }
    }

    public void setOnValidFenChanged(ValidFenListener listener) {
        this.onValidFenChanged = listener;
        validateFen();
    }

    public NewGameParams buildParamsOrNull() {
        boolean isRed = rbRed != null && rbRed.isSelected();
        boolean isRedFirst = rbRedFirst != null && rbRedFirst.isSelected(); // 读取先手选择
        String fen = fenTextArea != null ? fenTextArea.getText().trim() : "";
        if (fen.isEmpty()) fen = null;

        boolean timed = timedCheck != null && timedCheck.isSelected();
        int perSide = durationPerSideSpinner != null ? durationPerSideSpinner.getValue() : 0;
        int perMove = durationPerMoveSpinner != null ? durationPerMoveSpinner.getValue() : 0;

        if (fen != null) {
            try {
                new FENCode(fen);
            } catch (Exception e) {
                return null;
            }
        }

        return new NewGameParams(isRed, fen, timed, timed ? perSide : 0, timed ? perMove : 0, isRedFirst);
    }

    public record NewGameParams(
        boolean isRed,
        String fen,
        boolean timed,
        int durationPerSide,
        int durationPerMove,
        boolean isRedFirst
    ) {}
}
