/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundsphere.music.R
import com.soundsphere.music.utils.dimenResource
import com.soundsphere.music.ui.theme.hankenGrotesk

@Composable
fun AuthRegisterScreen(
    isLoading: Boolean,
    error: String?,
    onRegister: (username: String, email: String, password: String) -> Unit,
    onLogin: () -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val c = rememberEarthyAuthColors()

    Box(
        modifier = Modifier.fillMaxSize().background(c.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SplashLogoMark(
                boxSize = dimenResource(R.dimen.logo_size_auth),
                markSize = dimenResource(R.dimen.logo_size_auth_mark),
                containerColor = c.surface,
            )

            Spacer(Modifier.height(32.dp))

            Text(
                text = stringResource(R.string.auth_start_listening),
                color = c.primaryText,
                fontFamily = hankenGrotesk,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.auth_start_listening_subtitle),
                color = c.secondaryText,
                fontFamily = hankenGrotesk,
                fontSize = 16.sp,
                fontStyle = FontStyle.Italic,
            )

            Spacer(Modifier.height(32.dp))

            AuthLabeledField(
                label = stringResource(R.string.auth_username),
                value = username,
                onValueChange = { username = it },
                placeholder = stringResource(R.string.auth_username_placeholder),
                imeAction = ImeAction.Next,
            )

            Spacer(Modifier.height(16.dp))

            AuthLabeledField(
                label = stringResource(R.string.auth_email),
                value = email,
                onValueChange = { email = it },
                placeholder = stringResource(R.string.auth_email_placeholder),
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            )

            Spacer(Modifier.height(16.dp))

            AuthLabeledField(
                label = stringResource(R.string.auth_password),
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.auth_new_password_placeholder),
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
                isPassword = true,
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.auth_verification_note),
                color = c.secondaryText,
                fontFamily = hankenGrotesk,
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )

            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = error,
                    color = c.secondaryText,
                    fontFamily = hankenGrotesk,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(24.dp))

            AuthPillButton(
                label = stringResource(R.string.auth_create_account),
                isLoading = isLoading,
                onTap = { onRegister(username.trim(), email.trim(), password) },
            )

            Spacer(Modifier.height(24.dp))

            AuthFooter(
                prompt = stringResource(R.string.auth_already_have_account),
                actionLabel = stringResource(R.string.auth_login_link),
                onAction = onLogin,
            )
        }
    }
}
