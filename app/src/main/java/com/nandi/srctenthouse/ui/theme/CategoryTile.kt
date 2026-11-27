package com.nandi.srctenthouse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nandi.srctenthouse.data.EventCategory
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import com.nandi.srctenthouse.ui.theme.CardPlaceholderSurface

@Composable
fun TileEventCard(category: EventCategory, onClick: () -> Unit) {
    val coverUrl = category.coverThumbnail.ifBlank { category.coverImage }
    var imageLoaded by remember(category.id, category.coverImage) { mutableStateOf(false) }
    var imageLoadFailed by remember(category.id, category.coverImage) { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cardAspectRatio = if (maxWidth < 180.dp) 1.05f else 1.0f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspectRatio)
                .background(InkBackground, RoundedCornerShape(18.dp))
                .shadow(6.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MutedGoldBeige.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                .clickable(onClick = onClick)
        ) {
        AsyncImage(
            model = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onSuccess = {
                imageLoaded = true
                imageLoadFailed = false
            },
            onError = {
                imageLoaded = false
                imageLoadFailed = true
            }
        )
        if (!imageLoaded) {
            if (imageLoadFailed) {
                Box(Modifier.fillMaxSize().background(CardPlaceholderSurface), contentAlignment = Alignment.Center) {
                    Text("Preview unavailable", color = MutedGoldBeige, fontSize = 11.sp)
                }
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color(0xFF302B3A), CardPlaceholderSurface, Color(0xFF1C1B24)))
                    )
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.45f to Color.Black.copy(alpha = 0.5f),
                        1.0f to Color.Black.copy(alpha = 0.85f)
                    )
                )
            )
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 14.dp)) {
            Text(
                text = category.name,
                color = IvoryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(6.dp))
            GarlandDivider(dotCount = 5)
        }
        }
    }
}

@Composable
fun GarlandDivider(dotCount: Int = 7) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(dotCount) { index ->
            Box(
                modifier = Modifier
                    .size(if (index % 2 == 0) 6.dp else 4.dp)
                    .clip(CircleShape)
                    .background(MarigoldGold.copy(alpha = 0.9f))
            )
            if (index != dotCount - 1) Spacer(modifier = Modifier.width(6.dp))
        }
    }
}
