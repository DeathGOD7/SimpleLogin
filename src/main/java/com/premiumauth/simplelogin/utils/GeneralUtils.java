package com.premiumauth.simplelogin.utils;

import com.premiumauth.simplelogin.SimpleLoginPlugin;
import com.premiumauth.simplelogin.config.MessageManager;

public class GeneralUtils {
	public static void HandleException(Exception e) {
		HandleException(e.getMessage());
	}

	public static void HandleException(String msg) {
		MessageManager mm = SimpleLoginPlugin.getInstance().getMessageManager();
		String m = "";

		if (mm == null || mm.getMessage("general.exception").toString().contains("Missing message")) m = "Exception : {message}";
		else m = String.valueOf(mm.getMessage("general.exception"));

		SimpleLoginPlugin.getInstance().getLogger().severe(m.replace("{message}", msg));
	}
}
