// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Build
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight

@Composable
fun Theme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val material3 = Typography()
    val context = LocalContext.current
    val prefs = context.prefs()
    var mode by remember { mutableIntStateOf(prefs.getInt("nx_mode", 0)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { source,key ->
            if (key == "nx_mode") mode = source.getInt(key, 0)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val colorScheme = when {
        mode == 4 && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        mode == 3 || mode == 2 || (mode != 1 && dark) -> {
            val surface = if (mode == 3) Color.Black else Color(0xff0f172a)
            darkColorScheme(primary=Color(0xff6ee7ce), onPrimary=Color(0xff042e27),
                surfaceContainer=if(mode==3)Color(0xff101010) else Color(0xff18243a),
                surfaceContainerLow=if(mode==3)Color.Black else Color(0xff131e31),
                surfaceContainerHigh=if(mode==3)Color(0xff171717) else Color(0xff23324a),
                primaryContainer=Color(0xff154942),onPrimaryContainer=Color(0xffafffe7),
                secondary=Color(0xff5eead4), background=surface, surface=surface,
                secondaryContainer=Color(0xff134e4a),onSecondaryContainer=Color(0xffccfbf1))
        }
        else -> lightColorScheme(primary=Color(0xff006b5b),secondary=Color(0xff0f766e),
            surfaceContainer=Color.White,surfaceContainerLow=Color(0xffeef5f4),surfaceContainerHigh=Color(0xffe3f1ef),primaryContainer=Color(0xffc6f4e8),onPrimaryContainer=Color(0xff003d32),background=Color(0xfff5f7fa),surface=Color(0xfff5f7fa),
            secondaryContainer=Color(0xffccfbf1),onSecondaryContainer=Color(0xff134e4a))
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(
            titleLarge = material3.titleLarge.copy(fontWeight = FontWeight.Bold),
            titleMedium = material3.titleMedium.copy(fontWeight = FontWeight.Bold),
            titleSmall = material3.titleSmall.copy(fontWeight = FontWeight.Bold)
        ),
        shapes=androidx.compose.material3.Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(18.dp),
            large=RoundedCornerShape(22.dp),extraLarge=RoundedCornerShape(26.dp)),
        content = content
    )
}

const val previewDark = true
