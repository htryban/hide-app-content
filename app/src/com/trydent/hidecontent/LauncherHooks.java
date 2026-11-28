package com.trydent.hidecontent;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;

/**
 * Hooks in the Moto launcher (Launcher3 QuickStep, which draws Overview).
 *
 * <ul>
 *   <li>Each app's Overview menu gets "Hide content" (or "Show content" when hidden). The entry is a
 *       PinSystemShortcut instance that is recognised by identity; its label, icon and click are
 *       replaced.</li>
 *   <li>A hidden app's card is drawn as a placeholder (icon + "App content hidden") instead of its
 *       screenshot. This also covers the live tile (the app you swiped up from), which the launcher
 *       normally shows by punching a hole through to the app's window below.</li>
 *   <li>For hidden apps, the thumbnail counts as not a real snapshot (so Overview's screenshot action
 *       shows the "not allowed" message, as for secure apps) and its bitmap is not handed out (so the
 *       split-screen selection animation shows only the icon).</li>
 * </ul>
 */
final class LauncherHooks {
    private final XposedInterface xp;
    private final ClassLoader cl;

    private Field fThumbTask, fThumbDimPaint, fTaskKey, fKeyUserId;
    private Method mKeyPackage, mContainerGetTask, mContainerFromContext, mGetRecentsView,
            mGetThumbnailViews, mSetNeedFinish, mDismissMenu;
    private Class<?> taskViewCls, desktopTaskViewCls;
    private Constructor<?> pinCtor;

    /** Our menu entries (PinSystemShortcut instances) -> the task they act on. */
    private final Map<Object, Target> entries = new WeakHashMap<>();

    private volatile HiddenApps hidden;
    private Resources moduleRes;
    private Placeholder placeholder;

    private static final class Target {
        final Object task;
        final View taskView;

        Target(Object task, View taskView) {
            this.task = task;
            this.taskView = taskView;
        }
    }

    LauncherHooks(XposedInterface xp, ClassLoader cl) {
        this.xp = xp;
        this.cl = cl;
    }

    void install() throws Throwable {
        Class<?> thumb = cl.loadClass("com.android.quickstep.views.TaskThumbnailView");
        Class<?> task = cl.loadClass("com.android.systemui.shared.recents.model.Task");
        Class<?> taskKey = cl.loadClass("com.android.systemui.shared.recents.model.Task$TaskKey");
        Class<?> container = cl.loadClass("com.android.quickstep.views.TaskView$TaskContainer");
        Class<?> containerIface = cl.loadClass("com.android.quickstep.views.RecentsViewContainer");
        Class<?> overlayFactory = cl.loadClass("com.android.quickstep.TaskOverlayFactory");
        Class<?> shortcut = cl.loadClass("com.android.launcher3.popup.SystemShortcut");
        Class<?> pin = cl.loadClass("com.android.quickstep.TaskShortcutFactory$PinSystemShortcut");
        taskViewCls = cl.loadClass("com.android.quickstep.views.TaskView");
        try {
            desktopTaskViewCls = cl.loadClass("com.android.quickstep.views.DesktopTaskView");
        } catch (ClassNotFoundException ignored) {
        }

        fThumbTask = Refl.field(thumb, "mTask");
        fThumbDimPaint = Refl.field(thumb, "mDimmingPaintAfterClearing");
        fTaskKey = Refl.field(task, "key");
        fKeyUserId = Refl.field(taskKey, "userId");
        mKeyPackage = Refl.method(taskKey, "getPackageName");
        mContainerGetTask = Refl.method(container, "getTask");
        mContainerFromContext = Refl.method(containerIface, "containerFromContext", Context.class);
        mGetRecentsView = Refl.method(taskViewCls, "getRecentsView");
        mGetThumbnailViews = Refl.method(taskViewCls, "getThumbnailViews");
        mSetNeedFinish = Refl.method(shortcut, "setNeedFinishRecentTransition", boolean.class);
        mDismissMenu = Refl.method(shortcut, "dismissTaskMenuView");
        pinCtor = pin.getDeclaredConstructor(containerIface, container);
        pinCtor.setAccessible(true);

        hookThumbnail(thumb);
        hookMenu(overlayFactory, shortcut, pin);
    }

    // ---- state ----

    private HiddenApps hidden(Context c) {
        HiddenApps h = hidden;
        if (h == null) {
            synchronized (this) {
                if (hidden == null) {
                    Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
                    hidden = new HiddenApps(app);
                    Hook.log("hidden apps: " + hidden.all());
                }
                h = hidden;
            }
        }
        return h;
    }

    private synchronized Resources res(Context c) throws Exception {
        if (moduleRes == null) {
            moduleRes = c.getPackageManager().getResourcesForApplication(xp.getModuleApplicationInfo());
        }
        return moduleRes;
    }

    private Placeholder placeholder(Context c) throws Exception {
        if (placeholder == null) {
            Resources r = res(c);
            placeholder = new Placeholder(r.getDrawable(R.drawable.ic_hide_content, null).mutate(),
                    r.getString(R.string.content_hidden));
        }
        return placeholder;
    }

    private String pkg(Object task) throws Exception {
        return (String) mKeyPackage.invoke(fTaskKey.get(task));
    }

    private int user(Object task) throws Exception {
        return fKeyUserId.getInt(fTaskKey.get(task));
    }

    private boolean isHidden(View thumb) throws Exception {
        Object task = fThumbTask.get(thumb);
        return task != null && hidden(thumb.getContext()).isHidden(pkg(task), user(task));
    }

    // ---- thumbnails ----

    private void hookThumbnail(Class<?> thumb) throws Throwable {
        Method draw = thumb.getDeclaredMethod("drawOnCanvas",
                Canvas.class, float.class, float.class, float.class, float.class, float.class);
        xp.hook(draw).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            View v = (View) chain.getThisObject();
            if (!isHidden(v)) return chain.proceed();
            placeholder(v.getContext()).draw(v.getContext(), (Canvas) chain.getArg(0),
                    (Float) chain.getArg(1), (Float) chain.getArg(2), (Float) chain.getArg(3),
                    (Float) chain.getArg(4), (Float) chain.getArg(5), (Paint) fThumbDimPaint.get(v));
            return null;
        });

        xp.hook(thumb.getDeclaredMethod("isRealSnapshot"))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> isHidden((View) chain.getThisObject()) ? Boolean.FALSE : chain.proceed());

        xp.hook(thumb.getDeclaredMethod("getThumbnail"))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> isHidden((View) chain.getThisObject()) ? null : chain.proceed());
    }

    // ---- Overview app menu ----

    private void hookMenu(Class<?> overlayFactory, Class<?> shortcut, Class<?> pin) throws Throwable {
        // getEnabledShortcuts(TaskView, TaskContainer, boolean forAccessibility)
        Method enabled = Refl.methodByArity(overlayFactory, "getEnabledShortcuts", 3);
        xp.hook(enabled).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            if ((Boolean) chain.getArg(2) || !(result instanceof List)) return result;
            View taskView = (View) chain.getArg(0);
            if (desktopTaskViewCls != null && desktopTaskViewCls.isInstance(taskView)) return result;
            Object task = mContainerGetTask.invoke(chain.getArg(1));
            if (task == null) return result;
            Object rvc = mContainerFromContext.invoke(null, taskView.getContext());
            Object entry = pinCtor.newInstance(rvc, chain.getArg(1));
            mSetNeedFinish.invoke(entry, false);  // toggle in place; don't leave Overview / end the live tile
            synchronized (entries) {
                entries.put(entry, new Target(task, taskView));
            }
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) result;
            list.add(entry);
            return result;
        });

        xp.hook(shortcut.getDeclaredMethod("setIconAndLabelFor", View.class, TextView.class))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Target t = target(chain.getThisObject());
                    if (t == null) return chain.proceed();
                    View icon = (View) chain.getArg(0);
                    TextView label = (TextView) chain.getArg(1);
                    boolean isHidden = hidden(icon.getContext()).isHidden(pkg(t.task), user(t.task));
                    Resources r = res(icon.getContext());
                    Drawable d = r.getDrawable(isHidden ? R.drawable.ic_show_content : R.drawable.ic_hide_content, null).mutate();
                    if (icon.getBackgroundTintList() == null) d.setTint(label.getCurrentTextColor());
                    icon.setBackground(d);
                    label.setText(r.getString(isHidden ? R.string.show_content : R.string.hide_content));
                    return null;
                });

        try {
            xp.hook(shortcut.getDeclaredMethod("createAccessibilityAction", Context.class))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Target t = target(chain.getThisObject());
                        if (t == null) return chain.proceed();
                        AccessibilityNodeInfo.AccessibilityAction a =
                                (AccessibilityNodeInfo.AccessibilityAction) chain.proceed();
                        Context c = (Context) chain.getArg(0);
                        boolean isHidden = hidden(c).isHidden(pkg(t.task), user(t.task));
                        return new AccessibilityNodeInfo.AccessibilityAction(a.getId(),
                                res(c).getString(isHidden ? R.string.show_content : R.string.hide_content));
                    });
        } catch (NoSuchMethodException ignored) {
        }

        xp.hook(pin.getDeclaredMethod("onClick", View.class))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object entry = chain.getThisObject();
                    Target t = target(entry);
                    if (t == null) return chain.proceed();
                    String pkg = pkg(t.task);
                    int user = user(t.task);
                    boolean nowHidden = hidden(t.taskView.getContext()).toggle(pkg, user);
                    Hook.log((nowHidden ? "hid " : "showed ") + HiddenApps.key(pkg, user));
                    try {
                        mDismissMenu.invoke(entry);
                    } catch (Throwable e) {
                        Hook.log("dismiss menu", e);
                    }
                    redrawAll(t.taskView);
                    return null;
                });
    }

    private Target target(Object shortcut) {
        synchronized (entries) {
            return entries.get(shortcut);
        }
    }

    /** Redraws every task card in Overview (the toggled app may have several tasks or users' cards). */
    private void redrawAll(View taskView) throws Exception {
        Object rv = mGetRecentsView.invoke(taskView);
        if (!(rv instanceof ViewGroup)) {
            invalidateThumbs(taskView);
            return;
        }
        ViewGroup g = (ViewGroup) rv;
        for (int i = 0; i < g.getChildCount(); i++) {
            View child = g.getChildAt(i);
            if (taskViewCls.isInstance(child)) invalidateThumbs(child);
        }
    }

    private void invalidateThumbs(View taskView) throws Exception {
        Object[] thumbs = (Object[]) mGetThumbnailViews.invoke(taskView);
        if (thumbs == null) return;
        for (Object v : thumbs) {
            if (v instanceof View) ((View) v).invalidate();
        }
    }
}
