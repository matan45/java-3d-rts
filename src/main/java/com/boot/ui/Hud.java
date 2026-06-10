package com.boot.ui;

import com.boot.combat.TracerList;
import com.boot.core.Window;
import com.boot.ecs.EcsWorld;
import com.boot.ecs.components.AttackTarget;
import com.boot.ecs.components.BuildingType;
import com.boot.ecs.components.Harvester;
import com.boot.ecs.components.HealthState;
import com.boot.ecs.components.MovementState;
import com.boot.ecs.components.PathFollower;
import com.boot.ecs.components.ProductionQueue;
import com.boot.ecs.components.RenderTransform;
import com.boot.ecs.components.Selectable;
import com.boot.ecs.components.SupplyCash;
import com.boot.ecs.components.Team;
import com.boot.ecs.components.TeamOwner;
import com.boot.ecs.components.Transform;
import com.boot.ecs.components.UnitKind;
import com.boot.ecs.components.UnitOrder;
import com.boot.ecs.components.Veterancy;
import com.boot.economy.BuildingEconomy;
import com.boot.render.Renderer;
import com.boot.world.RtsCamera;
import com.boot.world.VisionGrid;
import dev.dominion.ecs.api.Entity;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import org.joml.Vector3f;

public final class Hud {

    private final ImGuiImplGlfw implGlfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 implGl3 = new ImGuiImplGl3();

    private final HudState state = new HudState();
    private Minimap minimap;
    private EcsWorld ecs;
    private VisionGrid visionGrid;
    private Renderer renderer;
    private TracerList tracers;
    private MinimapPings pings;

    private double frameMsEma = 16.0;

    private static final int PANEL_FLAGS =
            ImGuiWindowFlags.NoDecoration |
            ImGuiWindowFlags.NoMove |
            ImGuiWindowFlags.NoSavedSettings |
            ImGuiWindowFlags.NoBringToFrontOnFocus |
            ImGuiWindowFlags.NoNav;

    private static final int OVERLAY_FLAGS =
            ImGuiWindowFlags.NoDecoration |
            ImGuiWindowFlags.NoMove |
            ImGuiWindowFlags.NoSavedSettings |
            ImGuiWindowFlags.AlwaysAutoResize |
            ImGuiWindowFlags.NoFocusOnAppearing |
            ImGuiWindowFlags.NoNav |
            ImGuiWindowFlags.NoInputs;

    private static final int COL_BG          = 0xF01A1F26;
    private static final int COL_BG_DARK     = 0xF010141A;
    private static final int COL_ACCENT      = 0xFF3DA9FC;
    private static final int COL_CASH        = 0xFFFFD466;
    private static final int COL_POWER_OK    = 0xFF66E07A;
    private static final int COL_POWER_LOW   = 0xFFFF5566;
    private static final int COL_TAB_OFF     = 0xFF2A323D;
    private static final int COL_TAB_ON      = 0xFF3DA9FC;
    private static final int COL_BORDER      = 0xFF3A4250;
    private static final int COL_TEXT_DIM    = 0xFF8FA1B3;

    public void init(long windowHandle) {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);
        implGlfw.init(windowHandle, true);
        implGl3.init("#version 460");
    }

    public void attachMinimap(Minimap minimap) {
        this.minimap = minimap;
    }

    public void attachEcs(EcsWorld ecs) {
        this.ecs = ecs;
    }

    public void attachVisionGrid(VisionGrid visionGrid) {
        this.visionGrid = visionGrid;
    }

    public void attachWorld(Renderer renderer, TracerList tracers) {
        this.renderer = renderer;
        this.tracers = tracers;
    }

    public void attachPings(MinimapPings pings) {
        this.pings = pings;
    }

    public HudState state() { return state; }

    public void frame(float dt, Window window, RtsCamera camera, Vector3f hover, float alpha) {
        state.tick(dt);

        double frameMs = dt * 1000.0;
        frameMsEma += 0.1 * (frameMs - frameMsEma);
        double fps = frameMsEma > 0 ? 1000.0 / frameMsEma : 0;

        implGl3.newFrame();
        implGlfw.newFrame();
        ImGui.newFrame();

        float winW = window.width();
        float winH = window.height();

        drawWorldOverlays(window, camera, alpha);
        drawTopBar(winW);
        drawSidebar(winW, winH, camera);
        if (state.hasSelection() || state.hasUnitsSelected()) drawCommandBar(winW, winH);
        drawDebugOverlay(winW, winH, fps, camera, hover);
        if (state.dragActive) drawSelectionDrag();
        if (state.outcome != com.boot.core.GameSession.Outcome.PLAYING) drawEndScreen(winW, winH);

        ImGui.render();
        implGl3.renderDrawData(ImGui.getDrawData());
    }

    private void drawTopBar(float winW) {
        ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
        ImGui.setNextWindowSize(winW, UiLayout.TOP_BAR_HEIGHT, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, COL_BG_DARK);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 14f, 6f);

        if (ImGui.begin("##topbar", PANEL_FLAGS)) {
            ImGui.pushStyleColor(ImGuiCol.Text, COL_CASH);
            ImGui.text("$");
            ImGui.popStyleColor();
            ImGui.sameLine();
            ImGui.text(String.format("%,d", state.cash()));

            if (state.cashPerSecond != 0) {
                ImGui.sameLine();
                ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
                ImGui.text(String.format("(+$%d/s)", state.cashPerSecond));
                ImGui.popStyleColor();
            }

            ImGui.sameLine();
            ImGui.dummy(22, 0);
            ImGui.sameLine();

            int powColor = state.lowPower() ? COL_POWER_LOW : COL_POWER_OK;
            ImGui.pushStyleColor(ImGuiCol.Text, powColor);
            ImGui.text("Power");
            ImGui.popStyleColor();
            ImGui.sameLine();
            ImGui.text(String.format("%d / %d", state.powerConsumed, state.powerProduced));

            ImGui.sameLine();
            ImGui.dummy(22, 0);
            ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
            ImGui.text("USA  -  General  -  Skirmish");
            ImGui.popStyleColor();

            String timeText = state.formattedGameTime();
            ImVec2 sz = ImGui.calcTextSize(timeText);
            ImGui.sameLine(winW - sz.x - 18f);
            ImGui.text(timeText);
        }
        ImGui.end();
        ImGui.popStyleVar();
        ImGui.popStyleColor();
    }

    private void drawSidebar(float winW, float winH, RtsCamera camera) {
        float x = winW - UiLayout.SIDEBAR_WIDTH;
        float y = UiLayout.TOP_BAR_HEIGHT;
        float w = UiLayout.SIDEBAR_WIDTH;
        float h = winH - UiLayout.TOP_BAR_HEIGHT;

        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, COL_BG);
        ImGui.pushStyleColor(ImGuiCol.Border, COL_BORDER);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 8f);
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 4f, 4f);

        if (ImGui.begin("##sidebar", PANEL_FLAGS | ImGuiWindowFlags.NoScrollbar)) {
            drawTabs();
            ImGui.separator();
            drawBuildGrid();
            ImGui.dummy(0, 6);
            drawGeneralPowers();
            ImGui.dummy(0, 6);
            drawMapCashReadout();
            drawMinimapPanel(camera);
        }
        ImGui.end();
        ImGui.popStyleVar(2);
        ImGui.popStyleColor(2);
    }

    private void drawTabs() {
        HudState.Tab[] tabs = HudState.Tab.values();
        String[] labels = { "STRUCT", "UNITS", "UPGRADE" };
        float avail = UiLayout.SIDEBAR_WIDTH - 16f - (tabs.length - 1) * 4f;
        float bw = avail / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            boolean active = state.activeTab == tabs[i];
            ImGui.pushStyleColor(ImGuiCol.Button, active ? COL_TAB_ON : COL_TAB_OFF);
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, active ? COL_TAB_ON : 0xFF3A4250);
            ImGui.pushStyleColor(ImGuiCol.ButtonActive, COL_ACCENT);
            if (ImGui.button(labels[i], bw, 26)) {
                state.activeTab = tabs[i];
            }
            ImGui.popStyleColor(3);
            if (i < tabs.length - 1) ImGui.sameLine();
        }
    }

    private void drawBuildGrid() {
        HudState.Tab tab = state.activeTab;
        String[] items = state.currentTabItems();

        if (items.length == 0 && tab != HudState.Tab.STRUCTURES) {
            ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
            ImGui.textWrapped(state.selectionName.isEmpty()
                    ? "(Select a building to train units or buy upgrades)"
                    : "(" + state.selectionName + " has nothing to produce)");
            ImGui.popStyleColor();
            return;
        }

        int cols = 2;
        float pad = 4f;
        float bw = (UiLayout.SIDEBAR_WIDTH - 16f - pad * (cols - 1)) / cols;
        float bh = 50f;

        for (int i = 0; i < items.length; i++) {
            String name = items[i];
            int cost = costForTab(tab, name);
            boolean owned = tab == HudState.Tab.UPGRADES
                    && state.upgrades != null
                    && state.upgrades.has(Team.PLAYER, name);
            boolean affordable = !owned && (cost == 0 || state.cash() >= cost);

            int btnCol = affordable ? 0xFF2A323D : 0xFF1A1F25;
            int btnHoverCol = affordable ? 0xFF3A4555 : 0xFF22272E;
            ImGui.pushStyleColor(ImGuiCol.Button, btnCol);
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, btnHoverCol);
            ImGui.pushStyleColor(ImGuiCol.ButtonActive, COL_ACCENT);
            boolean clicked = ImGui.button("##b" + i, bw, bh);
            ImGui.popStyleColor(3);

            if (clicked && affordable) {
                switch (tab) {
                    case STRUCTURES -> state.pendingPlacementType = name;
                    case UNITS -> enqueueUnit(name, cost);
                    case UPGRADES -> purchaseUpgrade(name, cost);
                }
            }

            ImVec2 min = ImGui.getItemRectMin();
            ImVec2 max = ImGui.getItemRectMax();
            ImDrawList dl = ImGui.getWindowDrawList();
            ImVec2 ts = ImGui.calcTextSize(name);
            float tx = min.x + (max.x - min.x - ts.x) * 0.5f;
            float ty = min.y + (max.y - min.y - ts.y) * 0.5f - (cost > 0 ? 6f : 0f);
            int textCol = affordable ? 0xFFE8ECF1 : 0xFF6A727B;
            dl.addText(tx, ty, textCol, name);

            if (owned || cost > 0) {
                String costText = owned ? "OWNED" : "$" + cost;
                ImVec2 cs = ImGui.calcTextSize(costText);
                float cxText = min.x + (max.x - min.x - cs.x) * 0.5f;
                float cyText = max.y - cs.y - 4f;
                int costCol = owned ? COL_POWER_OK : affordable ? COL_CASH : COL_POWER_LOW;
                dl.addText(cxText, cyText, costCol, costText);
            }

            if (ImGui.isItemHovered()) {
                ImGui.beginTooltip();
                ImGui.text(name);
                if (cost > 0) {
                    ImGui.textDisabled("Cost: $" + cost);
                }
                int income = BuildingEconomy.income(name);
                if (income > 0) {
                    ImGui.textDisabled("Income: +$" + income + "/s");
                }
                ImGui.endTooltip();
            }

            if ((i + 1) % cols != 0) ImGui.sameLine(0f, pad);
        }
    }

    private void enqueueUnit(String name, int cost) {
        Entity b = state.selectedBuilding;
        if (b == null || !b.isEnabled()) return;
        ProductionQueue q = b.get(ProductionQueue.class);
        if (q == null || q.queue.size() >= ProductionQueue.MAX_QUEUE) return;
        if (state.economy.tryDebit(Team.PLAYER, cost)) {
            q.queue.add(name);
        }
    }

    private void purchaseUpgrade(String name, int cost) {
        if (state.upgrades == null || state.upgrades.has(Team.PLAYER, name)) return;
        if (!state.economy.tryDebit(Team.PLAYER, cost)) return;
        state.upgrades.grant(Team.PLAYER, name);
        if (com.boot.economy.UpgradeState.COMPOSITE_ARMOR.equals(name) && ecs != null && state.stats != null) {
            com.boot.economy.UpgradeState.applyCompositeArmor(ecs, state.stats, Team.PLAYER);
        }
    }

    private static int costForTab(HudState.Tab tab, String name) {
        return switch (tab) {
            case STRUCTURES -> BuildingEconomy.cost(name);
            case UNITS -> BuildingEconomy.unitCost(name);
            case UPGRADES -> BuildingEconomy.upgradeCost(name);
        };
    }

    private void drawGeneralPowers() {
        ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
        ImGui.text("General Powers");
        ImGui.popStyleColor();

        String[] powers = { "A10", "Para", "Spy" };
        float bw = 56f;
        for (int i = 0; i < powers.length; i++) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0xFF402A1A);
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0xFF604030);
            ImGui.button(powers[i], bw, 36);
            ImGui.popStyleColor(2);
            if (i < powers.length - 1) ImGui.sameLine();
        }
    }

    private void drawMapCashReadout() {
        ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
        ImGui.text(String.format("Map: $%,d", state.mapCashAvailable));
        ImGui.popStyleColor();
    }

    private void drawMinimapPanel(RtsCamera camera) {
        if (minimap == null) {
            ImGui.textDisabled("(no minimap)");
            return;
        }
        float size = UiLayout.SIDEBAR_WIDTH - 16f;
        ImVec2 cursor = ImGui.getCursorScreenPos();

        ImDrawList dl = ImGui.getWindowDrawList();
        dl.addRectFilled(cursor.x - 2, cursor.y - 2, cursor.x + size + 2, cursor.y + size + 2, COL_BG_DARK);

        ImGui.image(minimap.textureId(), size, size);

        float ws = minimap.worldSize();

        if (ecs != null) {
            ecs.dominion().findEntitiesWith(Transform.class, SupplyCash.class)
                    .stream().forEach(r -> {
                        Transform tt = r.comp1();
                        if (visionGrid != null
                                && visionGrid.stateAtWorld(tt.pos.x, tt.pos.z) == VisionGrid.UNEXPLORED) return;
                        float dx = cursor.x + (tt.pos.x / ws) * size;
                        float dz = cursor.y + (tt.pos.z / ws) * size;
                        dl.addCircleFilled(dx, dz, 2.5f, 0xFF22CC44);
                    });
        }

        if (pings != null) {
            for (MinimapPings.Ping p : pings.pings()) {
                float px = cursor.x + (p.x / ws) * size;
                float pz = cursor.y + (p.z / ws) * size;
                float frac = p.ttl / (float) MinimapPings.MAX_TTL;
                int alpha = (int) (90 + 165 * frac);
                int col = (alpha << 24) | 0x2233FF; // red, fading out
                dl.addCircle(px, pz, 3f + 3f * (1f - frac), col, 0, 2f);
            }
        }

        float cx = cursor.x + (camera.target().x / ws) * size;
        float cy = cursor.y + (camera.target().z / ws) * size;
        float viewExtent = Math.min(size * 0.5f, (camera.distance() / ws) * size * 0.9f);

        dl.addRect(cx - viewExtent, cy - viewExtent, cx + viewExtent, cy + viewExtent,
                COL_ACCENT, 0f, 0, 1.5f);
        dl.addCircleFilled(cx, cy, 3f, COL_ACCENT);
        dl.addRect(cursor.x, cursor.y, cursor.x + size, cursor.y + size, COL_BORDER, 0f, 0, 1.0f);
    }

    private void drawCommandBar(float winW, float winH) {
        float w = winW - UiLayout.SIDEBAR_WIDTH;
        float h = UiLayout.COMMAND_BAR_HEIGHT;
        float x = 0;
        float y = winH - h;

        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, COL_BG_DARK);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, 6f);

        if (ImGui.begin("##commandbar", PANEL_FLAGS)) {
            if (state.hasUnitsSelected()) {
                int n = state.selectedUnits.size();
                String title = n == 1
                        ? state.selectedUnits.get(0).get(UnitKind.class).type().label
                        : n + " units selected";
                ImGui.text(title);
                if (n == 1) {
                    Veterancy vet = state.selectedUnits.get(0).get(Veterancy.class);
                    if (vet != null && vet.rank > 0) {
                        ImGui.sameLine();
                        ImGui.dummy(6, 0);
                        ImGui.sameLine();
                        drawVeterancyChevrons(vet.rank);
                    }
                }
                ImGui.sameLine();
                ImGui.dummy(12, 0);
                ImGui.sameLine();

                UnitOrder.Stance active = currentStance();
                if (commandButton("Stop", false)) applyStop();
                ImGui.sameLine();
                if (commandButton("Aggressive", active == UnitOrder.Stance.AGGRESSIVE)) {
                    applyStance(UnitOrder.Stance.AGGRESSIVE);
                }
                ImGui.sameLine();
                if (commandButton("Guard", active == UnitOrder.Stance.GUARD)) {
                    applyStance(UnitOrder.Stance.GUARD);
                }
                ImGui.sameLine();
                if (commandButton("Hold Fire", active == UnitOrder.Stance.HOLD_FIRE)) {
                    applyStance(UnitOrder.Stance.HOLD_FIRE);
                }
            } else {
                ImGui.text(state.selectionName);
                ImGui.sameLine();
                ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
                ImGui.text("  " + state.selectionType);
                ImGui.popStyleColor();

                if (state.selectionMaxHp > 0) {
                    ImGui.sameLine();
                    float hpFrac = state.selectionHp / (float) state.selectionMaxHp;
                    int hpColor = hpFrac > 0.5f ? COL_POWER_OK
                                : hpFrac > 0.25f ? COL_CASH
                                : COL_POWER_LOW;
                    ImGui.pushStyleColor(ImGuiCol.Text, hpColor);
                    ImGui.text(String.format("   HP %d/%d", state.selectionHp, state.selectionMaxHp));
                    ImGui.popStyleColor();
                }

                ImGui.sameLine();
                ImGui.dummy(8, 0);
                ImGui.sameLine();
                drawVeterancyChevrons(state.selectionVeterancy);

                if (state.selectedBuilding != null && state.selectedBuilding.isEnabled()) {
                    ProductionQueue q = state.selectedBuilding.get(ProductionQueue.class);
                    if (q != null && !q.queue.isEmpty()) {
                        String head = q.queue.peek();
                        com.boot.units.UnitType type = com.boot.units.UnitType.byName(head);
                        int total = state.stats != null && type != null ? state.stats.buildTicks(type) : 1;
                        int pct = Math.min(99, q.progressTicks * 100 / Math.max(1, total));
                        ImGui.pushStyleColor(ImGuiCol.Text, COL_ACCENT);
                        ImGui.text(String.format("Building: %s %d%%   (queue %d)%s",
                                head, pct, q.queue.size(),
                                q.hasRally ? "   rally set" : ""));
                        ImGui.popStyleColor();
                    } else if (q != null) {
                        ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_DIM);
                        ImGui.text("Production idle — UNITS tab queues here; RMB sets rally");
                        ImGui.popStyleColor();
                    }
                }

                String[] cmds = { "Sell", "Repair", "Rally Point", "Power" };
                for (int i = 0; i < cmds.length; i++) {
                    ImGui.pushStyleColor(ImGuiCol.Button, 0xFF2A323D);
                    ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0xFF3A4555);
                    ImGui.button(cmds[i], 72, 36);
                    ImGui.popStyleColor(2);
                    if (i < cmds.length - 1) ImGui.sameLine();
                }
            }
        }
        ImGui.end();
        ImGui.popStyleVar();
        ImGui.popStyleColor();
    }

    private void drawEndScreen(float winW, float winH) {
        ImGui.setNextWindowPos(winW * 0.5f, winH * 0.45f, ImGuiCond.Always, 0.5f, 0.5f);
        ImGui.setNextWindowSize(380, 200, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, COL_BG_DARK);
        ImGui.pushStyleColor(ImGuiCol.Border, COL_BORDER);
        int flags = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoNav;
        if (ImGui.begin("##endscreen", flags)) {
            boolean win = state.outcome == com.boot.core.GameSession.Outcome.VICTORY;
            String title = win ? "VICTORY" : "DEFEAT";
            int color = win ? COL_POWER_OK : COL_POWER_LOW;
            ImVec2 ts = ImGui.calcTextSize(title);
            ImGui.setCursorPosX((380 - ts.x) * 0.5f);
            ImGui.pushStyleColor(ImGuiCol.Text, color);
            ImGui.text(title);
            ImGui.popStyleColor();
            ImGui.separator();
            ImGui.text("Difficulty for next match:");
            com.boot.core.GameSession.Difficulty[] diffs = com.boot.core.GameSession.Difficulty.values();
            for (int i = 0; i < diffs.length; i++) {
                if (commandButton(diffs[i].name(), state.pendingDifficulty == diffs[i])) {
                    state.pendingDifficulty = diffs[i];
                }
                if (i < diffs.length - 1) ImGui.sameLine();
            }
            ImGui.dummy(0, 8);
            ImGui.pushStyleColor(ImGuiCol.Button, 0xFF2A5A2A);
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0xFF3A7A3A);
            if (ImGui.button("Restart Match", 364, 40)) {
                state.restartRequested = true;
            }
            ImGui.popStyleColor(2);
        }
        ImGui.end();
        ImGui.popStyleColor(2);
    }

    private boolean commandButton(String label, boolean active) {
        ImGui.pushStyleColor(ImGuiCol.Button, active ? COL_TAB_ON : 0xFF2A323D);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered, active ? COL_TAB_ON : 0xFF3A4555);
        boolean clicked = ImGui.button(label, 84, 36);
        ImGui.popStyleColor(2);
        return clicked;
    }

    private UnitOrder.Stance currentStance() {
        for (Entity e : state.selectedUnits) {
            if (!e.isEnabled()) continue;
            UnitOrder o = e.get(UnitOrder.class);
            if (o != null) return o.stance;
        }
        return null;
    }

    private void applyStance(UnitOrder.Stance stance) {
        for (Entity e : state.selectedUnits) {
            if (!e.isEnabled()) continue;
            UnitOrder o = e.get(UnitOrder.class);
            if (o != null) o.stance = stance;
        }
    }

    private void applyStop() {
        for (Entity e : state.selectedUnits) {
            if (!e.isEnabled()) continue;
            PathFollower pf = e.get(PathFollower.class);
            if (pf != null) {
                pf.path.clear();
                pf.state = MovementState.IDLE;
            }
            UnitOrder o = e.get(UnitOrder.class);
            if (o != null) {
                o.kind = UnitOrder.Kind.IDLE;
                o.entity = null;
            }
            AttackTarget at = e.get(AttackTarget.class);
            if (at != null) at.target = null;
            Harvester h = e.get(Harvester.class);
            if (h != null) {
                h.targetPile = null;
                h.dropoff = null;
            }
        }
    }

    private void drawVeterancyChevrons(int vet) {
        ImDrawList dl = ImGui.getWindowDrawList();
        ImVec2 cursor = ImGui.getCursorScreenPos();
        float w = 8f, h = 7f, gap = 3f, yOff = 4f;
        for (int i = 0; i < 3; i++) {
            float x0 = cursor.x + i * (w + gap);
            float y0 = cursor.y + yOff;
            float ax = x0,        ay = y0 + h;
            float bx = x0 + w / 2, by = y0;
            float cx = x0 + w,    cy = y0 + h;
            if (i < vet) {
                dl.addTriangleFilled(ax, ay, bx, by, cx, cy, COL_CASH);
            } else {
                dl.addTriangle(ax, ay, bx, by, cx, cy, 0xFF555560, 1.2f);
            }
        }
        ImGui.dummy(3 * (w + gap), h + yOff);
    }

    private void drawDebugOverlay(float winW, float winH, double fps, RtsCamera camera, Vector3f hover) {
        float ox = winW - UiLayout.SIDEBAR_WIDTH - 10f;
        float oy = UiLayout.TOP_BAR_HEIGHT + 10f;
        ImGui.setNextWindowPos(ox, oy, ImGuiCond.Always, 1f, 0f);
        ImGui.setNextWindowBgAlpha(0.35f);
        if (ImGui.begin("##debug", OVERLAY_FLAGS)) {
            ImGui.text(String.format("FPS  %.0f   (%.2f ms)", fps, frameMsEma));
            Vector3f t = camera.target();
            ImGui.text(String.format("Cam  %.0f, %.0f, %.0f", t.x, t.y, t.z));
            ImGui.text(String.format("Dist %.0f   Yaw %.0f", camera.distance(), Math.toDegrees(camera.yaw())));
            if (hover != null) {
                ImGui.text(String.format("Hover %.0f, %.0f, %.0f", hover.x, hover.z, hover.y));
            } else {
                ImGui.text("Hover --");
            }
        }
        ImGui.end();
    }

    private static final int COL_TRACER     = 0xFF78E6FF;
    private static final int COL_HP_BACK    = 0xCC14100C;
    private static final int COL_HP_GREEN   = 0xFF50DC50;
    private static final int COL_HP_YELLOW  = 0xFF50C8F0;
    private static final int COL_HP_RED     = 0xFF3C3CE6;

    private final float[] projA = new float[2];
    private final float[] projB = new float[2];

    private void drawWorldOverlays(Window window, RtsCamera camera, float alpha) {
        if (renderer == null || ecs == null) return;
        ImDrawList dl = ImGui.getBackgroundDrawList();

        if (tracers != null) {
            for (TracerList.Tracer tr : tracers.tracers()) {
                boolean aIn = renderer.projectToScreen(tr.x0, tr.y0, tr.z0, camera, window, projA);
                boolean bIn = renderer.projectToScreen(tr.x1, tr.y1, tr.z1, camera, window, projB);
                if (!aIn && !bIn) continue;
                dl.addLine(projA[0], projA[1], projB[0], projB[1], COL_TRACER, 1.5f);
            }
        }

        ecs.dominion().findEntitiesWith(Transform.class, UnitKind.class, HealthState.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    UnitKind k = r.comp2();
                    HealthState hp = r.comp3();
                    boolean isPlayer = TeamOwner.isPlayer(r.entity());
                    if (!isPlayer && visionGrid != null
                            && visionGrid.stateAtWorld(t.pos.x, t.pos.z) != VisionGrid.VISIBLE) return;
                    Selectable sel = r.entity().get(Selectable.class);
                    boolean selected = isPlayer && sel != null && sel.selected;
                    if (hp.hp >= hp.maxHp && !selected) return;

                    float x = t.pos.x, y = t.pos.y, z = t.pos.z;
                    RenderTransform rt = r.entity().get(RenderTransform.class);
                    if (rt != null) {
                        x = rt.prev.x + (rt.curr.x - rt.prev.x) * alpha;
                        y = rt.prev.y + (rt.curr.y - rt.prev.y) * alpha;
                        z = rt.prev.z + (rt.curr.z - rt.prev.z) * alpha;
                    }
                    y += k.type().height + 0.7f;
                    if (!renderer.projectToScreen(x, y, z, camera, window, projA)) return;
                    drawHealthBar(dl, projA[0], projA[1], 26f, hp.hp / (float) hp.maxHp);
                    Veterancy vet = r.entity().get(Veterancy.class);
                    if (vet != null && vet.rank > 0) {
                        drawRankChevrons(dl, projA[0], projA[1] - 7f, vet.rank);
                    }
                });

        ecs.dominion().findEntitiesWith(Transform.class, BuildingType.class, HealthState.class)
                .stream().forEach(r -> {
                    Transform t = r.comp1();
                    HealthState hp = r.comp3();
                    boolean isPlayer = TeamOwner.isPlayer(r.entity());
                    if (!isPlayer && visionGrid != null
                            && visionGrid.stateAtWorld(t.pos.x, t.pos.z) == VisionGrid.UNEXPLORED) return;
                    boolean selected = state.selectedBuilding == r.entity();
                    if (hp.hp >= hp.maxHp && !selected) return;
                    if (!renderer.projectToScreen(t.pos.x, t.pos.y + 11f, t.pos.z, camera, window, projA)) return;
                    drawHealthBar(dl, projA[0], projA[1], 44f, hp.hp / (float) hp.maxHp);
                });
    }

    private static void drawRankChevrons(ImDrawList dl, float cx, float cy, int rank) {
        float w = 5f, h = 4f, gap = 2f;
        float total = rank * w + (rank - 1) * gap;
        float x0 = cx - total * 0.5f;
        for (int i = 0; i < rank; i++) {
            float x = x0 + i * (w + gap);
            dl.addTriangleFilled(x, cy, x + w * 0.5f, cy - h, x + w, cy, COL_CASH);
        }
    }

    private static void drawHealthBar(ImDrawList dl, float cx, float cy, float w, float frac) {
        float f = Math.max(0f, Math.min(1f, frac));
        float h = 4f;
        float x0 = cx - w * 0.5f;
        float y0 = cy - h * 0.5f;
        dl.addRectFilled(x0 - 1f, y0 - 1f, x0 + w + 1f, y0 + h + 1f, COL_HP_BACK);
        int col = f > 0.5f ? COL_HP_GREEN : f > 0.25f ? COL_HP_YELLOW : COL_HP_RED;
        dl.addRectFilled(x0, y0, x0 + w * f, y0 + h, col);
    }

    private void drawSelectionDrag() {
        ImDrawList dl = ImGui.getForegroundDrawList();
        dl.addRectFilled(state.dragX0, state.dragY0, state.dragX1, state.dragY1, 0x333DA9FC);
        dl.addRect(state.dragX0, state.dragY0, state.dragX1, state.dragY1, 0xFF3DA9FC, 0f, 0, 1.6f);
    }

    public void dispose() {
        if (minimap != null) minimap.dispose();
        implGl3.shutdown();
        implGlfw.shutdown();
        ImGui.destroyContext();
    }
}
