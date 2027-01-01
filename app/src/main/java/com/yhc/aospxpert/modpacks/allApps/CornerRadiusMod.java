package com.yhc.aospxpert.modpacks.allApps;

import static com.yhc.aospxpert.modpacks.XPrefs.Xprefs;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;

import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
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
	}

	private static boolean isRadius(Resources res, int id) {
		if (id == 0) return false;
		Boolean known = cache.get(id);
		if (known != null) return known;
		boolean result = false;
		try {
			String name = res.getResourceEntryName(id).toLowerCase();
			result = name.contains("corner_radius") || name.contains("cornerradius")
					|| (name.contains("corner") && name.contains("radius"));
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
