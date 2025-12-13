package ui.components;

import javafx.beans.InvalidationListener;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.beans.DefaultProperty;

/**
 * 一个“硬性比例”容器：始终把唯一子节点布局在给定宽:高比例的矩形内。
 *
 * 行为：
 * - 可用空间为 (width, height)
 * - 计算最大内接矩形，使其满足 ratio = w/h
 * - 子节点被 resizeRelocate 到该矩形，且居中
 *
 * 说明：用于棋盘预览区，确保 9:10 不会被 VBox/BorderPane 撑变形。
 */
@DefaultProperty("children")
public class AspectRatioPane extends Region {

    private double ratio = 0.9; // width / height, 默认 9:10 (棋盘比例)

    public AspectRatioPane() {
        this(0.9);
    }

    public AspectRatioPane(double ratio) {
        setRatio(ratio);
        // 尺寸变化时重布局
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
        if (getChildren().isEmpty()) return;

        Node child = getChildren().getFirst();
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 最大内接矩形：先按宽算高，不够再按高算宽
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
        // 给一个合理默认值
        return 900;
    }

    @Override
    protected double computePrefHeight(double width) {
        return 1000;
    }
}
