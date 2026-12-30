package com.jarves.mh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SetupExperienceHeader(
    step: Int,
    stageLabel: String,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val activeStep = step.coerceIn(1, 4)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stageLabel.uppercase(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                color = Color(0xFF8E8E93),
            )
            Text(
                "$activeStep / 4",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
        Text(
            title,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.7).sp,
            lineHeight = 35.sp,
            color = Color.White,
        )
        if (description.isNotBlank()) {
            Text(
                description,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                color = Color(0xFF8E8E93),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(4) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (index < activeStep) Color.White else Color(0xFF242426)),
                )
            }
        }
    }
}

@Composable
internal fun HarnessHomeHero(
    projectCount: Int,
    onQuickStart: () -> Unit,
    onNewProject: () -> Unit,
) {
    DepthCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        elevated = true,
        contentPadding = 22.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Projects",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.7).sp,
                color = Color.White,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF242426)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    projectCount.toString(),
                    modifier = Modifier.size(30.dp),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IosPrimaryPill(
                label = "New",
                modifier = Modifier.weight(1f),
                height = 52.dp,
                leading = {
                    Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(19.dp))
                },
                onClick = onNewProject,
            )
            IosSecondaryPill(
                label = "Chat",
                modifier = Modifier.weight(1f),
                height = 52.dp,
                leading = {
                    Icon(Icons.Default.Terminal, null, tint = Color.White, modifier = Modifier.size(18.dp))
                },
                onClick = onQuickStart,
            )
        }
    }
}
