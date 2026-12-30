/*
 * horizons-lite — the interactive physics fixture editor (roadmap: "Physics editor").
 *
 * Body type, shape and numbers go in; a live sketch and ready-to-paste Lua for
 * lib/horizons/physics.lua come out. The snippet follows the library's real
 * spec keys: type, x, y, angle (radians), w/h, r, points, x1..y2, density,
 * friction and restitution live in the builder table. The library has no key
 * for sensors or damping, so those are emitted as love.physics setters, and a
 * named category goes through physics.setFilter.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import android.app.*;
import android.content.*;
import android.content.ClipboardManager;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.*;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

import java.lang.ref.WeakReference;
import java.math.BigDecimal;
import java.util.*;

/** Interactive fixture editor: body type, shape and numbers in; ready-to-paste Lua out. */
final class PhysicsFixtureEditor {
    private PhysicsFixtureEditor() { }

    /** Receives the finished snippet. {@code canInsert} is polled while the window is open. */
    interface Sink {
        boolean canInsert();
        void insert(String lua);
    }

    private static final int STATIC = 0, DYNAMIC = 1, KINEMATIC = 2;
    private static final int BOX = 0, CIRCLE = 1, POLYGON = 2, SEGMENT = 3;
    private static final String[] TYPES = {"static", "dynamic", "kinematic"};
    private static final String[] SHAPES = {"box", "circle", "polygon", "segment"};
    private static final int MIN_POINTS = 3, MAX_POINTS = 8;
    /** physics.attach() scale: 30 pixels per metre, so Box2D mass = density * area(px) / 900. */
    private static final double PIXELS_PER_METRE_SQUARED = 900d;
    /** Lua keywords plus the names the snippet itself relies on. */
    private static final List<String> RESERVED = Arrays.asList("and", "break", "do", "else", "elseif", "end",
        "false", "for", "function", "goto", "if", "in", "local", "nil", "not", "or", "repeat", "return",
        "then", "true", "until", "while", "fixture", "physics", "world", "math", "love", "string", "table",
        "os", "io");
    private static WeakReference<Dialog> open = new WeakReference<>(null);

    /** Opens the editor. A no-op when the activity is gone or the sink is missing. */
    static void show(Activity activity, Sink sink) {
        if (activity == null || sink == null || activity.isFinishing() || activity.isDestroyed()) return;
        Dialog previous = open.get();
        if (previous != null && previous.isShowing()) previous.dismiss();
        new Editor(activity, sink).open();
    }

    private interface IndexAction { void run(int index); }

    /** Panel that never exceeds 80 % of the screen height, so a rotation simply re-measures it. */
    private static final class Panel extends LinearLayout {
        Panel(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int cap = Math.max(1, (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(
                Math.max(1, Math.min(MeasureSpec.getSize(heightSpec), cap)), MeasureSpec.AT_MOST));
        }
    }

    /** An editor field: a number with a default, or a polygon vertex typed as "x,y". */
    private static final class Field {
        final EditText view;
        final boolean point;
        final double fallback;
        boolean valid = true;
        double value, y;

        Field(Activity activity, String text, boolean point, boolean signed) {
            this.point = point;
            fallback = parse(text);
            view = editText(activity, text, point ? "x,y" : "", point ? InputType.TYPE_CLASS_TEXT
                : InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | (signed ? InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
        }

        /** Re-reads the text. Unreadable text is flagged and falls back to the default. */
        void read() {
            String text = view.getText().toString().trim();
            if (!point) {
                value = text.isEmpty() ? fallback : parse(text);
                valid = !Double.isNaN(value);
                if (!valid) value = fallback;
                return;
            }
            String[] parts = text.split("[,;\\s]+");
            valid = parts.length == 2 && !Double.isNaN(parse(parts[0])) && !Double.isNaN(parse(parts[1]));
            value = valid ? parse(parts[0]) : 0;
            y = valid ? parse(parts[1]) : 0;
        }
    }

    /** Single-line editor field styled like the node editor's, with the given keyboard type. */
    private static EditText editText(Activity activity, String text, String hint, int inputType) {
        EditText view = new EditText(activity);
        view.setText(text);
        view.setHint(hint);
        view.setTextSize(13);
        view.setTextColor(Workspace.COLOR_TEXT);
        view.setHintTextColor(Workspace.COLOR_MUTED);
        view.setSingleLine(true);
        view.setSelectAllOnFocus(true);
        view.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
            | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        view.setPadding(dp(10), dp(7), dp(10), dp(7));
        view.setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 8, true, false));
        view.setInputType(inputType);
        return view;
    }

    /** Live sketch: a ground line and the body in its type colour, scaled to fit, with the mass estimate. */
    private static final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int type = DYNAMIC, shape = BOX;
        private float angle, radius, worldX, worldY;
        /** Half extents of the unrotated shape and the offset of its centre from the body origin. */
        private float ex = 16, ey = 16, ox, oy;
        /** Local x,y pairs: box corners, polygon vertices or a segment's two endpoints. */
        private float[] points = new float[0];
        private boolean sensor;
        private String title = "", mass = "", warning = "";

        Preview(Context context) {
            super(context);
            setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 8, true, false));
            label.setTypeface(Typeface.MONOSPACE);
            label.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9,
                context.getResources().getDisplayMetrics()));
        }

        /** Takes the current values (pixels, degrees) and derives the labels. */
        void update(int type, int shape, float angle, float radius, float[] points,
                    float worldX, float worldY, double density, boolean sensor) {
            this.type = type;
            this.shape = shape;
            this.angle = angle;
            this.radius = Math.abs(radius);
            this.points = points;
            this.worldX = worldX;
            this.worldY = worldY;
            this.sensor = sensor;
            warning = "";
            double area = 0;
            String dims;
            if (shape == CIRCLE) {
                ex = ey = this.radius;
                ox = oy = 0;
                area = Math.PI * this.radius * this.radius;
                dims = "r " + num(this.radius);
            } else {
                float minX = points[0], maxX = minX, minY = points[1], maxY = minY;
                for (int i = 1; i < points.length / 2; i++) {
                    minX = Math.min(minX, points[i * 2]); maxX = Math.max(maxX, points[i * 2]);
                    minY = Math.min(minY, points[i * 2 + 1]); maxY = Math.max(maxY, points[i * 2 + 1]);
                }
                ex = (maxX - minX) / 2;
                ey = (maxY - minY) / 2;
                ox = (minX + maxX) / 2;
                oy = (minY + maxY) / 2;
                area = shape == BOX ? (maxX - minX) * (maxY - minY) : Math.abs(polygonArea(points));
                dims = shape == BOX ? num(maxX - minX) + " \u00d7 " + num(maxY - minY)
                    : shape == SEGMENT ? "length " + num(Math.hypot(maxX - minX, maxY - minY))
                    : points.length / 2 + " points";
                if (shape == POLYGON && !convex(points)) warning = "not convex \u2014 Box2D uses the convex hull";
            }
            title = TYPES[type].toUpperCase(Locale.ROOT) + " \u00b7 " + dims + (sensor ? " \u00b7 sensor" : "")
                + " \u00b7 at " + num(worldX) + ", " + num(worldY);
            // Box2D weighs density * area in square metres; edges have no area and only dynamic bodies move.
            mass = type == STATIC ? "immovable" : type == KINEMATIC ? "moved by code" : area <= 0 ? "no mass"
                : "mass \u2248 " + num(density * area / PIXELS_PER_METRE_SQUARED) + " kg";
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float width = getWidth(), height = getHeight();
            if (width <= 0 || height <= 0) return;
            float unit = dp(1), inset = unit * 10, top = inset + unit * 13, ground = height - inset * 2.4f;
            int accent = type == STATIC ? Workspace.COLOR_OTHER
                : type == DYNAMIC ? Workspace.SHEET_GOLD : Workspace.COLOR_LUA;
            // Zoom in powers of two so the rotated bounding box fills about 70 % of the sketch.
            double radians = Math.toRadians(angle);
            float cos = (float) Math.cos(radians), sin = (float) Math.sin(radians);
            float bx = Math.max(ex * Math.abs(cos) + ey * Math.abs(sin), 1), by = Math.max(ex * Math.abs(sin) + ey * Math.abs(cos), 1);
            float availW = width - inset * 2, availH = ground - top - inset;
            float zoom = 1;
            for (int power = -6; power <= 6; power++) {
                zoom = (float) Math.pow(2, power);
                if (bx * 2 * zoom <= availW * 0.7f && by * 2 * zoom <= availH * 0.7f) break;
            }
            // The bounding-box centre sits at (cx, cy); the body origin may be offset from it.
            float cx = width / 2f, cy = top + (ground - top) * 0.46f;
            float originX = cx - (ox * cos - oy * sin) * zoom, originY = cy - (ox * sin + oy * cos) * zoom;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, unit));
            paint.setColor(Workspace.COLOR_MUTED);
            canvas.drawLine(inset, ground, width - inset, ground, paint);
            // The body in its own frame: origin at (originX, originY), rotated by the angle.
            boolean closed = shape == BOX || shape == POLYGON && points.length >= 6;
            canvas.save();
            canvas.translate(originX, originY);
            canvas.rotate(angle);
            path.reset();
            if (closed) {
                path.moveTo(points[0] * zoom, points[1] * zoom);
                for (int i = 1; i < points.length / 2; i++) path.lineTo(points[i * 2] * zoom, points[i * 2 + 1] * zoom);
                path.close();
            } else if (shape == CIRCLE) {
                path.addCircle(0, 0, Math.max(radius * zoom, unit * 2), Path.Direction.CW);
            }
            if (shape != SEGMENT) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(accent);
                paint.setAlpha(0x4D);
                canvas.drawPath(path, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(shape == SEGMENT ? unit * 3 : Math.max(unit, unit * 1.5f));
            paint.setAlpha(0xFF);
            paint.setColor(accent);
            paint.setPathEffect(sensor ? new DashPathEffect(new float[]{unit * 5, unit * 4}, 0) : null);
            if (shape == SEGMENT) canvas.drawLine(points[0] * zoom, points[1] * zoom, points[2] * zoom, points[3] * zoom, paint);
            else canvas.drawPath(path, paint);
            paint.setPathEffect(null);
            // Local +x axis: the direction the angle is measured from.
            paint.setStrokeWidth(Math.max(1, unit));
            paint.setColor(Workspace.COLOR_TEXT);
            paint.setAlpha(0x99);
            canvas.drawLine(0, 0, Math.max(bx, by) * zoom * 0.75f + unit * 6, 0, paint);
            canvas.restore();
            // Origin cross.
            paint.setAlpha(0xCC);
            canvas.drawLine(originX - unit * 4, originY, originX + unit * 4, originY, paint);
            canvas.drawLine(originX, originY - unit * 4, originX, originY + unit * 4, paint);
            // Labels.
            label.setColor(Workspace.COLOR_TEXT);
            canvas.drawText(title, inset, inset + unit * 8, label);
            label.setTextAlign(Paint.Align.RIGHT);
            label.setColor(accent);
            canvas.drawText(mass, width - inset, inset + unit * 8, label);
            label.setTextAlign(Paint.Align.LEFT);
            label.setColor(Workspace.COLOR_DANGER);
            canvas.drawText(warning, inset, ground + unit * 9, label);
        }
    }

    // ------------------------------------------------------------ the window

    private static final class Editor {
        private final Activity activity;
        private final Sink sink;
        private final Dialog dialog;
        /** Numbers shared by every shape plus the polygon vertices; the shape numbers sit in their own fields. */
        private final List<Field> common = new ArrayList<>();
        private final List<Field> pointFields = new ArrayList<>();
        private Field x, y, angle, density, friction, restitution, damping;
        private Field boxWidth, boxHeight, radius, segX1, segY1, segX2, segY2;
        private EditText category, name;
        private CheckBox sensor, requireLine;
        private TextView[] typeChips = new TextView[TYPES.length];
        private TextView[] shapeChips = new TextView[SHAPES.length];
        private LinearLayout shapeFields;
        private TextView addPoint, hint, lua, copyButton, insertButton;
        private CodeLoveDialogHeader.Action headerInsert;
        private Preview preview;
        private int type = DYNAMIC, shape = BOX;
        private boolean ready, valuesValid = true;
        private final TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (ready) refresh(); }
        };

        Editor(Activity activity, Sink sink) {
            this.activity = activity;
            this.sink = sink;
            dialog = new CodeLoveNotice.HostDialog(activity);
            // Default polygon: a regular hexagon of radius 48, clockwise on screen (y grows downward).
            for (int i = 0; i < 6; i++) {
                double a = Math.PI * 2 * i / 6;
                pointFields.add(new Field(activity, num(round2(Math.cos(a) * 48)) + ", "
                    + num(round2(Math.sin(a) * 48)), true, false));
            }
        }

        void open() {
            View panel = build();
            dialog.setContentView(panel);
            dialog.setCanceledOnTouchOutside(true);
            panel.requestFocus();
            dialog.setOnDismissListener(d -> { if (open.get() == dialog) open = new WeakReference<>(null); });
            open = new WeakReference<>(dialog);
            try {
                dialog.show();
            } catch (RuntimeException e) {
                open = new WeakReference<>(null);
                return;
            }
            // Width capped at 460 dp; the Panel caps its own height at 80 % of the screen.
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
                window.setLayout(Math.max(1, Math.min(dp(460), metrics.widthPixels - dp(32))),
                    WindowManager.LayoutParams.WRAP_CONTENT);
            }
            HorizonsKit.assembleIn(panel, 0);
            ready = true;
            refresh();
        }

        /** False (after dismissing) once the owning activity is gone. */
        private boolean usable() {
            if (!activity.isFinishing() && !activity.isDestroyed()) return true;
            dialog.dismiss();
            return false;
        }

        // -------------------------------------------------------------- layout

        private View build() {
            LinearLayout panel = new Panel(activity);
            panel.setBackground(HorizonsKit.smoothPanel(
                Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));
            panel.setPadding(dp(14), dp(6), dp(14), dp(10));
            panel.setFocusableInTouchMode(true);
            CodeLoveDialogHeader header = new CodeLoveDialogHeader(activity, "PHYSICS FIXTURE",
                android.R.string.cancel, WorkspaceIconView.CHECK, android.R.string.ok, false);
            header.close.setContentDescription("Close");
            header.close.setOnClickListener(v -> dialog.dismiss());
            headerInsert = header.primary;
            headerInsert.setContentDescription("Insert");
            if (Build.VERSION.SDK_INT >= 26) headerInsert.setTooltipText("Insert");
            headerInsert.setOnClickListener(v -> insert());
            panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
            hint = text("", 11, Workspace.COLOR_MUTED, Typeface.DEFAULT);
            hint.setPadding(dp(2), dp(4), dp(2), dp(8));
            panel.addView(hint, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout body = column();
            body.setPadding(0, 0, 0, dp(6));
            ScrollView scroll = new ScrollView(activity);
            scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
            panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

            x = number("400", true); y = number("300", true); angle = number("0", true);
            density = number("1", false); friction = number("0.4", false); restitution = number("0.2", false);
            damping = number("0", false);
            common.addAll(Arrays.asList(x, y, angle, density, friction, restitution, damping));
            boxWidth = number("64", false); boxHeight = number("64", false); radius = number("32", false);
            segX1 = number("-100", true); segY1 = number("0", true); segX2 = number("100", true); segY2 = number("0", true);
            category = editText(activity, "default", "", InputType.TYPE_CLASS_TEXT);
            name = editText(activity, "body", "", InputType.TYPE_CLASS_TEXT);

            body.addView(caption("BODY TYPE"));
            body.addView(segmented(TYPES, typeChips, index -> { type = index; refresh(); }));
            body.addView(caption("SHAPE"));
            body.addView(segmented(SHAPES, shapeChips, index -> { shape = index; rebuildShapeFields(); refresh(); }));
            shapeFields = column();
            body.addView(shapeFields);
            body.addView(caption("PLACEMENT"));
            body.addView(row(cell("X", x.view), cell("Y", y.view), cell("ANGLE (DEG)", angle.view)));
            body.addView(caption("MATERIAL"));
            body.addView(row(cell("DENSITY", density.view), cell("FRICTION", friction.view),
                cell("RESTITUTION", restitution.view), cell("DAMPING (DYNAMIC)", damping.view)));
            LinearLayout toggles = row();
            sensor = toggle(toggles, "sensor", false, 1f, 0);
            requireLine = toggle(toggles, "include require line", true, 1.4f, dp(6));
            body.addView(toggles);
            body.addView(row(cell("CATEGORY", category), cell("LUA VARIABLE NAME", name)));
            body.addView(note("Categories map to physics.category(name); a body collides with every "
                + "category unless you give physics.setFilter a mask. The name is the Lua variable for the body."));
            preview = new Preview(activity);
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(140));
            previewParams.topMargin = dp(10);
            body.addView(preview, previewParams);

            copyButton = button("COPY");
            copyButton.setOnClickListener(v -> copy());
            insertButton = button("INSERT");
            insertButton.setOnClickListener(v -> insert());
            LinearLayout luaHead = row();
            luaHead.setGravity(Gravity.CENTER_VERTICAL);
            luaHead.addView(caption("LUA"), new LinearLayout.LayoutParams(0, -2, 1f));
            luaHead.addView(copyButton, params(0, dp(6)));
            luaHead.addView(insertButton, params(0, 0));
            body.addView(luaHead);
            lua = text("", 10, Workspace.COLOR_TEXT, Typeface.MONOSPACE);
            lua.setTextIsSelectable(true);
            lua.setPadding(dp(10), dp(8), dp(10), dp(8));
            lua.setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 8, true, false));
            ScrollView luaScroll = new ScrollView(activity);
            luaScroll.addView(lua, new FrameLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams luaParams = new LinearLayout.LayoutParams(-1, dp(110));
            luaParams.topMargin = dp(6);
            body.addView(luaScroll, luaParams);
            body.addView(note("Assumes world exists (physics.attach). INSERT pastes the Lua into the open "
                + ".lua file; untick the require line when the file already loads the library."));

            for (Field field : allNumbers()) field.view.addTextChangedListener(watcher);
            for (Field point : pointFields) point.view.addTextChangedListener(watcher);
            category.addTextChangedListener(watcher);
            name.addTextChangedListener(watcher);
            rebuildShapeFields();
            return panel;
        }

        /** Number field; signed only where negative values make sense (no minus key otherwise). */
        private Field number(String value, boolean signed) {
            return new Field(activity, value, false, signed);
        }

        /** Swaps in the fields of the selected shape; typed values stay in the fields themselves. */
        private void rebuildShapeFields() {
            shapeFields.removeAllViews();
            switch (shape) {
                case BOX:
                    shapeFields.addView(row(cell("WIDTH", boxWidth.view), cell("HEIGHT", boxHeight.view)));
                    break;
                case CIRCLE:
                    shapeFields.addView(row(cell("RADIUS", radius.view)));
                    break;
                case SEGMENT:
                    shapeFields.addView(row(cell("X1", segX1.view), cell("Y1", segY1.view)));
                    shapeFields.addView(row(cell("X2", segX2.view), cell("Y2", segY2.view)));
                    shapeFields.addView(note("A one-way edge with no mass. Endpoints are relative to X, Y."));
                    break;
                default:
                    LinearLayout rows = column();
                    for (Field point : pointFields) rows.addView(pointRow(point));
                    shapeFields.addView(rows);
                    if (addPoint == null) {
                        addPoint = button("+ ADD POINT");
                        addPoint.setOnClickListener(v -> insertPoint());
                    }
                    detach(addPoint);
                    shapeFields.addView(addPoint, new LinearLayout.LayoutParams(-1, -2));
                    shapeFields.addView(note("3\u20138 points, clockwise (y grows downward), convex. "
                        + "Hold a point's number to remove it."));
                    break;
            }
        }

        private LinearLayout pointRow(final Field point) {
            LinearLayout row = row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            int number = pointFields.indexOf(point) + 1;
            TextView index = text(String.valueOf(number), 10, Workspace.SHEET_GOLD,
                Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            index.setGravity(Gravity.CENTER);
            index.setMinWidth(dp(30));
            index.setMinHeight(dp(34));
            index.setBackground(HorizonsKit.plate(Workspace.SHEET_CONTROL_TOP, 6, true, false));
            index.setContentDescription("Hold to remove point " + number);
            index.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                removePoint(point);
                return true;
            });
            row.addView(index, params(0, dp(6)));
            detach(point.view);
            row.addView(point.view, params(1f, 0));
            return row;
        }

        /** Adds a vertex on the ring through the existing points, on the open side between last and first. */
        private void insertPoint() {
            if (!ready || pointFields.size() >= MAX_POINTS) return;
            float[] points = polygonPoints();
            int n = points.length / 2;
            double cx = 0, cy = 0, meanRadius = 0;
            for (int i = 0; i < n; i++) {
                cx += points[i * 2];
                cy += points[i * 2 + 1];
            }
            cx /= n;
            cy /= n;
            for (int i = 0; i < n; i++) meanRadius += Math.hypot(points[i * 2] - cx, points[i * 2 + 1] - cy);
            double mx = (points[0] + points[(n - 1) * 2]) / 2d, my = (points[1] + points[(n - 1) * 2 + 1]) / 2d;
            double a = Math.atan2(my - cy, mx - cx), r = meanRadius / n;
            Field added = new Field(activity, num(round2(cx + Math.cos(a) * r)) + ", " + num(round2(cy + Math.sin(a) * r)),
                true, false);
            added.view.addTextChangedListener(watcher);
            pointFields.add(added);
            rebuildShapeFields();
            refresh();
        }

        private void removePoint(Field point) {
            if (!ready) return;
            if (pointFields.size() <= MIN_POINTS) {
                CodeLoveNotice.show(activity, "A polygon needs at least " + MIN_POINTS + " points");
                return;
            }
            pointFields.remove(point);
            rebuildShapeFields();
            refresh();
        }

        // -------------------------------------------------------- view helpers

        private TextView text(String value, float size, int color, Typeface face) {
            TextView view = new TextView(activity);
            view.setText(value);
            view.setTextSize(size);
            view.setTextColor(color);
            view.setTypeface(face);
            return view;
        }

        private TextView caption(String value) {
            TextView view = text(value, 9, Workspace.SHEET_GOLD, Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            view.setLetterSpacing(0.12f);
            view.setPadding(dp(2), dp(12), dp(2), dp(5));
            return view;
        }

        private TextView note(String value) {
            TextView view = text(value, 10, Workspace.COLOR_MUTED, Typeface.DEFAULT);
            view.setPadding(dp(2), dp(6), dp(2), dp(2));
            return view;
        }

        private TextView button(String label) {
            TextView view = text(label, 11, Workspace.COLOR_TEXT, Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(12), dp(8), dp(12), dp(8));
            view.setFocusable(true);
            HorizonsKit.hudPress(view);
            return view;
        }

        /** Mirrors CodeLoveDialogHeader.Action: accent fill when live, bordered field when not. */
        private void styleButton(TextView view, boolean primary, boolean enabled) {
            view.setEnabled(enabled);
            view.setAlpha(enabled ? 1f : 0.7f);
            view.setTextColor(!enabled ? Workspace.COLOR_MUTED
                : primary ? Workspace.actionText(Workspace.COLOR_FOLDER) : Workspace.COLOR_TEXT);
            view.setBackground(HorizonsKit.plate(enabled && primary
                ? Workspace.actionBackground(Workspace.COLOR_FOLDER) : Workspace.COLOR_FIELD, 6,
                !(enabled && primary), false));
        }

        /** A themed checkbox from the shared modal kit, added to the row with the given weight. */
        private CheckBox toggle(LinearLayout row, String label, boolean checked, float weight, int leftMargin) {
            LinearLayout box = column();
            CheckBox check = CodeLoveModal.checkboxRow(activity, box, label, checked, () -> { if (ready) refresh(); });
            row.addView(box, params(weight, leftMargin));
            return check;
        }

        private LinearLayout column() {
            LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);
            return layout;
        }

        /** Horizontal row; equal-weight cells separated by a 6 dp gap. */
        private LinearLayout row(View... cells) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < cells.length; i++) row.addView(cells[i], params(1f, i == 0 ? 0 : dp(6)));
            return row;
        }

        /** Row parameters: weighted width (0 wraps) and a left margin. */
        private static LinearLayout.LayoutParams params(float weight, int leftMargin) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(weight > 0 ? 0 : -2, -2, weight);
            params.leftMargin = leftMargin;
            return params;
        }

        private LinearLayout cell(String label, View field) {
            LinearLayout cell = column();
            cell.addView(text(label, 9, Workspace.COLOR_MUTED, Typeface.MONOSPACE), new LinearLayout.LayoutParams(-2, -2));
            detach(field);
            cell.addView(field, params(1f, dp(3)));
            return cell;
        }

        private LinearLayout segmented(String[] labels, final TextView[] chips, final IndexAction onSelect) {
            LinearLayout row = row();
            for (int i = 0; i < labels.length; i++) {
                final int index = i;
                TextView chip = text(labels[i].toUpperCase(Locale.ROOT), 10, Workspace.COLOR_MUTED,
                    Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(dp(34));
                chip.setPadding(dp(4), 0, dp(4), 0);
                HorizonsKit.hudPress(chip);
                chip.setOnClickListener(v -> { if (ready) onSelect.run(index); });
                chips[i] = chip;
                row.addView(chip, params(1f, i == 0 ? 0 : dp(4)));
            }
            return row;
        }

        private void paintChips(TextView[] chips, int selected) {
            for (int i = 0; i < chips.length; i++) {
                boolean on = i == selected;
                chips[i].setTextColor(on ? Workspace.actionText(Workspace.COLOR_FOLDER) : Workspace.COLOR_MUTED);
                chips[i].setBackground(HorizonsKit.plate(on ? Workspace.actionBackground(Workspace.COLOR_FOLDER)
                    : Workspace.COLOR_FIELD, 8, true, false));
            }
        }

        private static void detach(View view) {
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        }

        // ------------------------------------------------------------ live state

        /** Every field that currently takes part in the snippet. */
        private List<Field> allNumbers() {
            List<Field> fields = new ArrayList<>(common);
            switch (shape) {
                case BOX: fields.add(boxWidth); fields.add(boxHeight); break;
                case CIRCLE: fields.add(radius); break;
                case SEGMENT: fields.addAll(Arrays.asList(segX1, segY1, segX2, segY2)); break;
                default: fields.addAll(pointFields); break;
            }
            return fields;
        }

        /** The polygon as local x,y pairs in pixels. */
        private float[] polygonPoints() {
            float[] points = new float[pointFields.size() * 2];
            for (int i = 0; i < pointFields.size(); i++) {
                pointFields.get(i).read();
                points[i * 2] = (float) pointFields.get(i).value;
                points[i * 2 + 1] = (float) pointFields.get(i).y;
            }
            return points;
        }

        private void refresh() {
            boolean insertable = sink.canInsert();
            valuesValid = true;
            for (Field field : allNumbers()) {
                field.read();
                valuesValid &= field.valid;
                field.view.setTextColor(field.valid ? Workspace.COLOR_TEXT : Workspace.COLOR_DANGER);
            }
            paintChips(typeChips, type);
            paintChips(shapeChips, shape);
            boolean dynamic = type == DYNAMIC;
            damping.view.setEnabled(dynamic);
            damping.view.setAlpha(dynamic ? 1f : 0.45f);
            if (addPoint != null) styleButton(addPoint, false, pointFields.size() < MAX_POINTS);
            lua.setText(buildLua());
            updatePreview();
            boolean enable = insertable && valuesValid;
            headerInsert.setEnabled(enable);
            styleButton(insertButton, true, enable);
            styleButton(copyButton, false, true);
            hint.setText(!insertable ? "open a .lua file to insert"
                : !valuesValid ? "Fix the red value to insert."
                : "Tune the numbers \u2014 the sketch and the Lua below update live.");
        }

        private void updatePreview() {
            float w = (float) boxWidth.value / 2, h = (float) boxHeight.value / 2;
            float[] points;
            switch (shape) {
                case BOX: points = new float[]{-w, -h, w, -h, w, h, -w, h}; break;
                case SEGMENT:
                    points = new float[]{(float) segX1.value, (float) segY1.value, (float) segX2.value, (float) segY2.value};
                    break;
                case POLYGON: points = polygonPoints(); break;
                default: points = new float[0]; break;
            }
            preview.update(type, shape, (float) angle.value, (float) radius.value, points,
                (float) x.value, (float) y.value, density.value, sensor.isChecked());
        }

        // ---------------------------------------------------------- Lua output

        /** Builds the snippet from the real spec keys of lib/horizons/physics.lua. */
        private String buildLua() {
            String id = identifier(name.getText().toString());
            StringBuilder out = new StringBuilder();
            out.append("-- physics fixture: ").append(SHAPES[shape]).append(' ').append(TYPES[type]).append('\n');
            if (requireLine.isChecked()) out.append("local physics = require(\"lib.horizons.physics\")\n");
            // Builders return a rig: Body methods work on it directly, and
            // .fixture / .body / .shape stay reachable.
            out.append("local ").append(id).append(" = physics.").append(SHAPES[shape])
                .append("(world, { x = ").append(num(x.value)).append(", y = ").append(num(y.value));
            switch (shape) {
                case BOX:
                    out.append(", w = ").append(num(boxWidth.value)).append(", h = ").append(num(boxHeight.value)).append(',');
                    break;
                case CIRCLE:
                    out.append(", r = ").append(num(radius.value)).append(',');
                    break;
                case SEGMENT:
                    out.append(", x1 = ").append(num(segX1.value)).append(", y1 = ").append(num(segY1.value))
                        .append(", x2 = ").append(num(segX2.value)).append(", y2 = ").append(num(segY2.value)).append(',');
                    break;
                default:
                    out.append(",\n    points = {");
                    for (Field point : pointFields) out.append(' ').append(num(point.value)).append(", ").append(num(point.y));
                    out.append(" },");
                    break;
            }
            boolean typed = type != DYNAMIC;
            double degrees = angle.value;
            if (typed || degrees != 0) {
                out.append("\n    ");
                if (typed) out.append("type = \"").append(TYPES[type]).append("\", ");
                if (degrees != 0) out.append("angle = math.rad(").append(num(degrees)).append("), ");
                out.setLength(out.length() - 2);
                out.append(',');
            }
            out.append("\n    density = ").append(num(density.value)).append(", friction = ")
                .append(num(friction.value)).append(", restitution = ").append(num(restitution.value))
                .append(" })\n");
            double drag = damping.value;
            if (type == DYNAMIC && drag != 0) out.append(id).append(":setLinearDamping(").append(num(drag)).append(")\n");
            if (sensor.isChecked()) out.append(id).append(".fixture:setSensor(true)\n");
            String named = category.getText().toString().trim();
            if (!named.isEmpty() && !"default".equals(named)) {
                out.append("physics.setFilter(").append(id).append(", { category = \"")
                    .append(luaString(named)).append("\" })\n");
            }
            return out.toString();
        }

        private void insert() {
            if (!usable()) return;
            if (!sink.canInsert() || !valuesValid) {
                refresh();
                return;
            }
            sink.insert(lua.getText().toString());
            dialog.dismiss();
        }

        private void copy() {
            if (!usable()) return;
            try {
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard == null) {
                    CodeLoveNotice.show(activity, "Clipboard unavailable");
                    return;
                }
                clipboard.setPrimaryClip(ClipData.newPlainText("physics fixture", lua.getText()));
                // Android 13+ already provides clipboard confirmation.
                if (Build.VERSION.SDK_INT < 33) CodeLoveNotice.show(activity, "Lua copied to clipboard");
            } catch (RuntimeException e) {
                CodeLoveNotice.error(activity, "Copy failed: " + e.getMessage());
            }
        }
    }

    // --------------------------------------------------------------- helpers

    /** Shortest exact literal: integers without ".0", no trailing zeros, never exponent notation. */
    private static String num(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "0";
        if (value == 0d) value = 0d;
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static double round2(double value) {
        return Math.round(value * 100) / 100d;
    }

    private static double parse(String text) {
        try {
            double value = Double.parseDouble(text);
            return Double.isNaN(value) || Double.isInfinite(value) ? Double.NaN : value;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Signed shoelace area: positive when the points wind clockwise on screen (y grows downward). */
    private static double polygonArea(float[] points) {
        double area = 0;
        int n = points.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += points[i * 2] * points[j * 2 + 1] - points[j * 2] * points[i * 2 + 1];
        }
        return area / 2;
    }

    /** True when every turn bends the same way (Box2D needs convex polygons). */
    private static boolean convex(float[] points) {
        int sign = 0, n = points.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n, k = (i + 2) % n;
            double cross = (points[j * 2] - points[i * 2]) * (points[k * 2 + 1] - points[j * 2 + 1])
                - (points[j * 2 + 1] - points[i * 2 + 1]) * (points[k * 2] - points[j * 2]);
            if (cross == 0) continue;
            if (sign == 0) sign = cross > 0 ? 1 : -1;
            else if (sign != (cross > 0 ? 1 : -1)) return false;
        }
        return true;
    }

    /** Turns typed text into a Lua identifier that never shadows the snippet's own names. */
    private static String identifier(String raw) {
        String name = raw.trim().replaceAll("[^A-Za-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (name.isEmpty()) return "body";
        if (Character.isDigit(name.charAt(0))) name = "_" + name;
        return RESERVED.contains(name) ? name + "_" : name;
    }

    private static String luaString(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static int dp(float value) {
        return HorizonsKit.dp(value);
    }
}
