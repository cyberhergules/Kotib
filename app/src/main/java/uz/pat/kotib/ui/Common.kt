package uz.pat.kotib.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.pat.kotib.data.Category
import uz.pat.kotib.util.Prefs

val Brand = Color(0xFF1F6FEB)
val ExpenseRed = Color(0xFFD32F2F)
val IncomeGreen = Color(0xFF2E7D32)
/** Bosh sahifadagi "200k / 25k" ranglari (qorong'ida ham yaxshi o'qiladi) */
val MoneyGreen = Color(0xFF22B36B)
val MoneyRed = Color(0xFFF0524A)

/** Tanlangan mavzu: butun ilova bo'ylab darhol o'zgaradi */
object ThemeState {
    var mode by mutableStateOf("system")
    private var loaded = false

    fun load(ctx: Context) {
        if (!loaded) {
            mode = Prefs(ctx).theme
            loaded = true
        }
    }

    fun choose(ctx: Context, m: String) {
        mode = m
        Prefs(ctx).theme = m
    }
}

@Composable
fun isDarkActive(): Boolean {
    val ctx = LocalContext.current
    ThemeState.load(ctx)
    return when (ThemeState.mode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
}

private val Black = Color(0xFF000000)

/** Minimal palitra: neytral fon, bitta ko'k urg'u (dizayn kanvasi bilan bir xil) */
private val LightScheme = lightColorScheme(
    primary = Color(0xFF2F5FD0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8EEFC),
    onPrimaryContainer = Color(0xFF13306F),
    secondaryContainer = Color(0xFFEEF1F6),
    onSecondaryContainer = Color(0xFF16181D),
    background = Color(0xFFFAFAF9),
    onBackground = Color(0xFF16181D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF16181D),
    surfaceVariant = Color(0xFFEFF1F4),
    onSurfaceVariant = Color(0xFF5F6672),
    outline = Color(0xFFB8BCC4),
    outlineVariant = Color(0xFFE6E7EA),
    errorContainer = Color(0xFFFDECEA),
    onErrorContainer = Color(0xFF8A1C12),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAF9),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF4F4F2),
    surfaceContainerHighest = Color(0xFFF0F0EE),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF8AB0FF),
    onPrimary = Color(0xFF0B1B44),
    primaryContainer = Color(0xFF1B2C55),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondaryContainer = Color(0xFF1C1E22),
    onSecondaryContainer = Color(0xFFE6E7EA),
    background = Black,
    onBackground = Color(0xFFEDEDEF),
    surface = Black,
    onSurface = Color(0xFFEDEDEF),
    surfaceVariant = Color(0xFF1C1E22),
    onSurfaceVariant = Color(0xFFA3A8B2),
    outline = Color(0xFF5A5F69),
    outlineVariant = Color(0xFF26292E),
    errorContainer = Color(0xFF3A1512),
    onErrorContainer = Color(0xFFFFDAD5),
    surfaceContainerLowest = Black,
    surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF101112),
    surfaceContainerHigh = Color(0xFF17181A),
    surfaceContainerHighest = Color(0xFF1E2023),
)

@Composable
fun KotibTheme(content: @Composable () -> Unit) {
    val dark = isDarkActive()
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}

/** Ingichka chegarali oq karta */
@Composable
fun MinimalCard(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) { content() }
    }
}

@Composable
fun ScreenTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
        Text(text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 0.5.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun StatCard(title: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Card(
        modifier = modifier.then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Text(value, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun InfoCard(
    text: String,
    action: String? = null,
    warn: Boolean = false,
    onAction: () -> Unit = {},
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f).padding(vertical = 8.dp), fontSize = 14.sp)
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun ListRow(
    title: String,
    sub: String? = null,
    leading: String? = null,
    trailing: String? = null,
    trailingColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Text(leading, fontSize = 22.sp, modifier = Modifier.width(38.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, fontWeight = FontWeight.SemiBold, color = trailingColor)
        }
    }
}

/** Kategoriyalar to'ri (3 ustun) */
@Composable
fun CategoryGrid(categories: List<Category>, selected: String?, onSelect: (Category) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { c ->
                    val isSel = c.name == selected
                    OutlinedCard(
                        modifier = Modifier.weight(1f).clickable { onSelect(c) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(if (isSel) 2.dp else 1.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(c.emoji, fontSize = 22.sp)
                            Text(c.name, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 13.sp)
    }
}

fun categoryEmoji(categories: List<Category>, name: String?): String =
    if (name == null) "❔" else categories.firstOrNull { it.name == name }?.emoji ?: "📦"
