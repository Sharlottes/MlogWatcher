package mlogwatcher.ui;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.math.geom.Vec2;
import arc.scene.Element;
import arc.scene.Group;
import arc.scene.event.Touchable;
import arc.scene.ui.ImageButton;
import arc.scene.ui.Label;
import arc.scene.ui.TextButton;
import arc.scene.ui.Tooltip;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.Nullable;
import mindustry.Vars;
import mindustry.game.EventType;
import mindustry.game.Schematic;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.graphics.Pal;
import mindustry.input.InputHandler;
import mindustry.logic.LAssembler;
import mindustry.logic.LStatement;
import mindustry.logic.LStatements;
import mindustry.ui.FileChooser;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.blocks.logic.LogicBlock;
import mlogwatcher.ProcessorUpdater;
import mlogwatcher.ProcessorUpdater.VersionSelection;
import mlogwatcher.websocket.api.ProgramId;

import java.util.Arrays;

import static mindustry.Vars.ui;
import static mlogwatcher.ProcessorUpdater.VersionSelection.*;

public class MlogWatcherToolbar {
    private static final String ID_VARIABLE = "*id";

    public static boolean autoInject = false;
    private static MlogWatcherToolbar instance;

    public static void init() {
        instance = new MlogWatcherToolbar();
        Vars.ui.hudGroup.addChild(instance.container);
        Events.on(EventType.ResetEvent.class, e -> setAutoInject(false));
    }

    public static void setLastCode(String code) {
        if (instance == null) return;

        instance.code = code;
        instance.programId = getProgramId(code);
        instance.container.visible = true;
    }

    public static void setLastSchematic(Schematic schematic) {
        if (instance == null) return;

        instance.schematic = schematic;
        instance.updateSchematicTooltip();
        instance.container.visible = true;
    }

    public static String getLastCode() {
        return instance == null ? null : instance.code;
    }

    private static final Vec2 tmp = new Vec2();
    private final Table container;
    private final Table bar;

    private String code = null;
    private ProgramId programId = null;
    private Schematic schematic = null;
    private Label schematicTooltipName = null;
    private Element placementUi = null;

    private MlogWatcherToolbar() {
        container = new Table();
        container.setFillParent(true);
        container.bottom();
        // Do not block map input outside the toolbar itself.
        container.touchable = Touchable.childrenOnly;
        // Keep the toolbar above whatever the game's input group currently shows at the bottom,
        // and clear of the bottom-right HUD controls when the window is too narrow.
        container.update(this::updatePosition);

        bar = new Table(Styles.black6);
        bar.margin(2f);

        bar.add("MlogWatcher").pad(0, 10, 0, 5).color(Pal.accent);
        bar.left().margin(0f).defaults().pad(0f).left();

        bar.button(Icon.logic, Styles.clearNonei, () -> ProcessorUpdater.insertLogic(code))
                .size(40f)
                .disabled(b -> code == null || ProcessorUpdater.lastTappedLogicBuild == null)
                .tooltip("@mlogwatcher.inject.last.code");

        // clearNoneTogglei has no disabled colors, so borrow them from the regular clearNonei style.
        ImageButton.ImageButtonStyle clearNoneTogglei = new ImageButton.ImageButtonStyle(Styles.clearNoneTogglei);
        clearNoneTogglei.disabled = Styles.clearNonei.disabled;
        clearNoneTogglei.imageDisabled = Styles.clearNonei.imageDisabled;
        clearNoneTogglei.imageUpColor = Styles.clearNonei.imageUpColor;
        clearNoneTogglei.imageDisabledColor = Styles.clearNonei.imageDisabledColor;
        bar.button(Icon.spray, clearNoneTogglei, () -> setAutoInject(!autoInject))
                .size(40f)
                .disabled(b -> code == null)
                .checked(b -> autoInject)
                .tooltip("@mlogwatcher.inject.last.code.auto");

        bar.button(Icon.map, Styles.clearNonei, this::updateMap)
                .size(40f)
                .disabled(b -> code == null || programId == null)
                .tooltip("@mlogwatcher.inject.last.code.map");

        bar.image().growY().width(4f).pad(6f).color(Color.gray);

        Tooltip schematicTooltip = new Tooltip(t -> {
            t.background(Styles.black8).margin(4f);
            t.add("@mlogwatcher.build.last.schematic");
            t.row();
            schematicTooltipName = t.add("").left().color(Color.lightGray).get();
        });

        bar.button(Icon.paste, Styles.clearNonei, () -> Vars.control.input.useSchematic(schematic))
                .size(40f)
                .disabled(b -> schematic == null)
                .get().addListener(schematicTooltip);

        container.visible = false;
        container.add(bar);
    }

    private static void setAutoInject(boolean autoInject) {
        MlogWatcherToolbar.autoInject = autoInject;
        Vars.content.blocks().each(b -> b instanceof LogicBlock, b -> b.configurable = !autoInject);
        if (autoInject) {
            Vars.control.input.config.forceHide();
        }
    }

    private void updateSchematicTooltip() {
        if (schematicTooltipName == null) return;
        schematicTooltipName.setText(schematic == null ? "" : schematic.name());
    }

    private static @Nullable ProgramId getProgramId(String code) {
        Seq<LStatement> statements = LAssembler.read(code, false);
        for (LStatement statement : statements) {
            if (statement instanceof LStatements.SetStatement set && set.to.equals(ID_VARIABLE) && set.from.length() > 2
                    && set.from.charAt(0) == '"' && set.from.charAt(set.from.length() - 1) == '"') {
                String substring = set.from.substring(1, set.from.length() - 1).replace("\\n", "\n");
                return ProgramId.parse(substring);
            }
        }

        Log.info("[MlogWatcher] Failed to parse program ID from code");
        return null;
    }

    private void updateMap() {
        BaseDialog dialog = new BaseDialog("@mlogwatcher.update.map");
        dialog.cont.pane(p -> {
            p.margin(10f);
            p.table(Tex.button, t -> {
                t.add("@mlogwatcher.program.id").color(Pal.accent).padTop(10f).padBottom(20f).row();
                t.image().color(Color.gray).fillX().height(2f).pad(0f, 20f, 5f, 20f).row();
                t.add(programId.toUiString()).left().pad(0f, 40f, 0f, 40f).row();
                t.image().color(Color.gray).fillX().height(2f).pad(5f, 20f, 20f, 20f).row();

                TextButton.TextButtonStyle style = Styles.flatt;
                t.defaults().size(400f, 60f).left();
                t.button("@mlogwatcher.update.map.exact", Icon.refresh, style, () -> updateMap(dialog, exact)).marginLeft(12f).row();
                t.button("@mlogwatcher.update.map.compatible", Icon.up, style, () -> updateMap(dialog, compatible)).marginLeft(12f).row();
                t.button("@mlogwatcher.update.map.any", Icon.hammer, style, () -> updateMap(dialog, any)).marginLeft(12f).row();
                t.button("@back", Icon.left, style, dialog::hide).padTop(10f).marginLeft(12f);
            });
        });

        dialog.addCloseListener();
        dialog.show();
    }

    private void updateMap(BaseDialog dialog, VersionSelection versionSelection) {
        ProcessorUpdater.updateAllProcessorsOnMap(code, programId, ID_VARIABLE, versionSelection);
        dialog.hide();
    }

    private void updatePosition() {
        float offset = bottomUiHeight();
        if (container.translation.y != offset) {
            container.translation.y = offset;
        }

        float shift = horizontalShift();
        if (container.translation.x != shift) {
            container.translation.x = shift;
        }
    }

    /**
     * Returns the horizontal shift needed to keep the centered toolbar clear of the bottom-right HUD controls.
     * The result is zero when there is no overlap.
     */
    private float horizontalShift() {
        Element controls = bottomRightControls();
        if (controls == null || !isEffectivelyVisible(controls)) return 0f;

        // Bounds of the centered toolbar, ignoring the shift applied on the previous frame.
        Vec2 barPos = bar.localToStageCoordinates(tmp.set(0f, 0f));
        float barLeft = barPos.x - container.translation.x;
        float barBottom = barPos.y;
        float barRight = barLeft + bar.getWidth();
        float barTop = barBottom + bar.getHeight();

        Vec2 controlsPos = controls.localToStageCoordinates(tmp.set(0f, 0f));
        float controlsLeft = controlsPos.x;
        float controlsBottom = controlsPos.y;
        float controlsRight = controlsLeft + controls.getWidth();
        float controlsTop = controlsBottom + controls.getHeight();

        float gap = Scl.scl(6f);
        boolean overlaps = barRight + gap > controlsLeft && barLeft < controlsRight + gap
                && barTop + gap > controlsBottom && barBottom < controlsTop + gap;
        if (!overlaps) return 0f;

        // Slide left until the toolbar's right edge clears the controls, but keep it on screen.
        return Math.max(controlsLeft - gap - barRight, gap - barLeft);
    }

    /**
     * Returns the placement UI frame shown in the bottom-right corner of the HUD.
     * Its toggler is a full-screen container, so the actual on-screen bounds belong to its content table.
     */
    private @Nullable Element bottomRightControls() {
        if (placementUi != null && placementUi.getScene() != null) return placementUi;

        Group hud = Vars.ui.hudGroup;
        if (hud == null || hud.getScene() == null) {
            placementUi = null;
            return null;
        }

        // The frame has no name, but the input row inside of it does.
        Element anchor = hud.find("inputTable");
        if (anchor == null) return null;

        Element toggler = anchor;
        while (toggler.parent != null && toggler.parent != hud) {
            toggler = toggler.parent;
        }
        if (toggler.parent != hud || !(toggler instanceof Group group)) return null;

        placementUi = null;
        for (Element child : group.getChildren()) {
            if (isEffectivelyVisible(child) && child.getWidth() > 0f && child.getHeight() > 0f) {
                placementUi = child;
                break;
            }
        }
        return placementUi;
    }

    /**
     * Returns the height of the bottom UI currently shown by the game's input group.
     * The group itself is a full-screen layout container, so measure the top of its visible contents instead.
     */
    private static float bottomUiHeight() {
        InputHandler input = Vars.control.input;
        Group uiGroup = input == null ? null : input.uiGroup;
        if (uiGroup == null || !uiGroup.visible || uiGroup.getScene() == null) return 0f;

        float groupHeight = uiGroup.getHeight();
        float sceneHeight = uiGroup.getScene().getHeight();
        if (groupHeight <= 0f || sceneHeight <= 0f) return 0f;

        // If the group is ever sized to its content, its height is the offset we need.
        if (groupHeight < sceneHeight - 0.5f) return groupHeight;

        // Otherwise skip the group's fill-parent wrappers and measure their visible bottom-anchored contents.
        float[] height = {0f};
        uiGroup.forEach(element -> {
            if (!isEffectivelyVisible(element) || element.getWidth() <= 0f || element.getHeight() <= 0f) return;
            if (element.getHeight() >= sceneHeight - 0.5f) return;

            Vec2 top = element.localToStageCoordinates(tmp.set(0f, element.getHeight()));
            height[0] = Math.max(height[0], top.y);
        });

        return height[0];
    }

    private static boolean isEffectivelyVisible(Element element) {
        for (Element current = element; current != null; current = current.parent) {
            if (!current.visible) return false;
        }
        return true;
    }
}
