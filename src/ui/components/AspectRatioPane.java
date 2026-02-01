package ui.components;

import javafx.beans.InvalidationListener;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.beans.DefaultProperty;

@DefaultProperty("children")
public class AspectRatioPane extends Region {

    private double ratio = 0.9; // width / height, 默认 9:10

    public AspectRatioPane() {
        this(0.9);
    }

    public AspectRatioPane(double ratio) {
        setRatio(ratio);
        // 监听窗口尺寸
        InvalidationListener l = obs -> requestLayout();
        widthProperty().addListener(l);
        heightProperty().addListener(l);
    }

    /**
     * 覆写为 public，使 FXML 可以通过 @DefaultProperty("children") 添加子节点。
     */
    @Override
    public ObservableList<Node> getChildren() {
        return super.getChildren();
    }

    public double getRatio() {
        return ratio;
    }

    public void setRatio(double ratio) {
        if (ratio <= 0 || Double.isNaN(ratio) || Double.isInfinite(ratio)) {
            throw new IllegalArgumentException("ratio must be > 0");
        }
        this.ratio = ratio;
        requestLayout();
    }

    @Override
    protected void layoutChildren() {
        // 撑满裁剪。
        if (getChildren().isEmpty()) return;

        Node child = getChildren().getFirst();
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return;

        double targetW = w;
        double targetH = targetW / ratio;
        if (targetH > h) {
            targetH = h;
            targetW = targetH * ratio;
        }

        double x = (w - targetW) / 2.0;
        double y = (h - targetH) / 2.0;

        child.resizeRelocate(x, y, targetW, targetH);
    }

    @Override
    protected double computePrefWidth(double height) {
        return 900;
    }

    @Override
    protected double computePrefHeight(double width) {
        return 1000;
    }
}
