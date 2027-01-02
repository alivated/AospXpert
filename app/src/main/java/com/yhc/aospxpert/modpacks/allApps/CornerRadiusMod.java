package com.yhc.aospxpert.modpacks.allApps;

import static com.yhc.aospxpert.modpacks.XPrefs.Xprefs;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;

import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import com.yhc.aospxpert.modpacks.XposedModPack;

/** Scales every dimension whose resource name mentions a corner radius. */
@SuppressWarnings("RedundantThrows")
public class CornerRadiusMod extends XposedModPack {
	private static float scale = 1f;
	private static boolean hooked = false;
	private static final ConcurrentHashMap<Integer, Boolean> cache = new ConcurrentHashMap<>();

	public CornerRadiusMod(Context context) {
		super(context);
	}

	@Override
	public void updatePrefs(String... Key) {
		scale = Xprefs.getSliderFloat("UICornerRadius", 100f) / 100f;
	}

	@Override
	public boolean listensTo(String packageName) {
		return true;
	}

	@Override
	public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpParam) throws Throwable {
		if (hooked) return; //a process can load several packages
		hooked = true;

		XC_MethodHook resourcesHook = new XC_MethodHook() {
			@Override
			protected void afterHookedMethod(MethodHookParam param) {
				if (scale != 1f && isRadius((Resources) param.thisObject, (int) param.args[0])) {
					apply(param);
				}
			}
		};

		XC_MethodHook typedArrayHook = new XC_MethodHook() {
			@Override
			protected void afterHookedMethod(MethodHookParam param) {
				if (scale == 1f) return;
				TypedArray array = (TypedArray) param.thisObject;
				if (isRadius(array.getResources(), array.getResourceId((int) param.args[0], 0))) {
					apply(param);
				}
			}
		};

		for (String method : new String[]{"getDimension", "getDimensionPixelSize", "getDimensionPixelOffset"}) {
			XposedBridge.hookAllMethods(Resources.class, method, resourcesHook);
			XposedBridge.hookAllMethods(TypedArray.class, method, typedArrayHook);
		}

		if ("com.android.systemui".equals(lpParam.packageName)) hookVolumePanel(lpParam.classLoader);
	}

	/** Volume panel pills and circles don't all use radius dimensions, so reshape them directly. */
	private static void hookVolumePanel(ClassLoader loader) {
		Class<?> dialog = XposedHelpers.findClassIfExists("com.android.systemui.volume.VolumeDialogImpl", loader);
		if (dialog == null) return;
		XposedBridge.hookAllMethods(dialog, "showH", new XC_MethodHook() {
			@Override
			protected void afterHookedMethod(MethodHookParam param) {
				if (scale == 1f) return;
				View root = (View) XposedHelpers.getObjectField(param.thisObject, "mDialogView");
				if (root != null) root.post(() -> reshape(root));
			}
		});
	}

	private static void reshape(View view) {
		float radius = Math.min(view.getWidth(), view.getHeight()) / 2f * scale;
		reshape(view.getBackground(), radius);
		if (view instanceof ViewGroup) {
			ViewGroup group = (ViewGroup) view;
			for (int i = 0; i < group.getChildCount(); i++) reshape(group.getChildAt(i));
		}
	}

	private static void reshape(Drawable drawable, float radius) {
		if (drawable instanceof LayerDrawable) {
			LayerDrawable layers = (LayerDrawable) drawable;
			for (int i = 0; i < layers.getNumberOfLayers(); i++) reshape(layers.getDrawable(i), radius);
		} else if (drawable instanceof DrawableWrapper) {
			reshape(((DrawableWrapper) drawable).getDrawable(), radius);
		} else if (drawable instanceof GradientDrawable) {
			GradientDrawable shape = (GradientDrawable) drawable.mutate();
			if (shape.getShape() == GradientDrawable.OVAL) {
				shape.setShape(GradientDrawable.RECTANGLE);
				shape.setCornerRadius(radius);
				return;
			}
			float[] radii = null;
			try {
				radii = shape.getCornerRadii();
			} catch (Throwable ignored) {}
			if (radii != null) { //keep square corners square
				float[] result = new float[radii.length];
				for (int i = 0; i < radii.length; i++) result[i] = radii[i] > 0 ? radius : 0;
				shape.setCornerRadii(result);
			} else if (shape.getCornerRadius() > 0) {
				shape.setCornerRadius(radius);
			}
		}
	}

	private static boolean isRadius(Resources res, int id) {
		if (id == 0) return false;
		Boolean known = cache.get(id);
		if (known != null) return known;
		boolean result = false;
		try {
			String name = res.getResourceEntryName(id).toLowerCase();
			result = name.contains("corner_radius") || name.contains("cornerradius")
					|| (name.contains("corner") && name.contains("radius"))
					|| (name.startsWith("volume_") && (name.contains("radius") || name.endsWith("width_half")));
		} catch (Throwable ignored) {}
		cache.put(id, result);
		return result;
	}

	private static void apply(XC_MethodHook.MethodHookParam param) {
		Object value = param.getResult();
		if (value instanceof Float) {
			param.setResult((float) value * scale);
		} else if (value instanceof Integer) {
			param.setResult(Math.round((int) value * scale));
		}
	}
}
