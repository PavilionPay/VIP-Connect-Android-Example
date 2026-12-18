package com.pavilionpay.vipconnect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandingView(
    viewModel: VIPSessionUrlViewModel,
    sessionStatus: String?,
    setSessionUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Chooses the patron for the next session: one already enrolled, or a new one who enrolls in the session.
    var patronType by remember { mutableStateOf(PatronType.EXISTING) }

    // For an existing patron: a test SSN Pavilion gave you. Empty uses the built-in test patron.
    // Masked, never logged and never saved.
    var testSSN by remember { mutableStateOf("") }

    Surface {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 150.dp)
                .padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            Text(
                text = "VIP Connect\nReference App",
                fontSize = 32.sp,
                fontWeight = FontWeight.Light,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.weight(1f))

            val options = listOf(PatronType.EXISTING to "Existing patron", PatronType.NEW to "New patron")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (type, label) ->
                    SegmentedButton(
                        selected = patronType == type,
                        onClick = {
                            patronType = type
                            // The test SSN only applies to an existing patron; a new patron gets a generated test ID number.
                            if (type == PatronType.NEW) testSSN = ""
                            focusManager.clearFocus()
                        },
                        enabled = !loading,
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) {
                        Text(label)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (patronType == PatronType.EXISTING) {
                OutlinedTextField(
                    value = testSSN,
                    onValueChange = { value -> testSSN = value.filter(Char::isDigit).take(9) },
                    placeholder = { Text("Test SSN (optional)", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    singleLine = true,
                    enabled = !loading,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(modifier = Modifier.height(56.dp))
            }

            // The result of the last VIP Connect session, if there was one
            Text(
                text = sessionStatus ?: "",
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 16.dp)
                    .height(48.dp)
            )

            Button(
                onClick = {
                    focusManager.clearFocus()
                    scope.launch {
                        loading = true
                        try {
                            // Steps to launch a VIP Connect session:
                            // 1. Create a VIP Connect session (a real app gets the session id from its backend).
                            // 2. Open the SDK url, with the session id in the fragment, in an Auth Tab.
                            val sessionId = viewModel.getPatronSessionId(patronType, testSSN)
                            setSessionUrl(viewModel.createVIPSessionUrl(sessionId))
                        } catch (e: Exception) {
                            errorMessage = e.message ?: "Could not create a session."
                        }
                        loading = false
                    }
                },
                enabled = !loading,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .wrapContentWidth()
                    .padding(bottom = 48.dp)
                    .height(56.dp),
            ) {
                Text("Launch VIP SDK")
            }
        }

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x65000000)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(Modifier.size(80.dp))
            }
        }

        errorMessage?.let { message ->
            AlertDialog(onDismissRequest = { errorMessage = null },
                confirmButton = {
                    TextButton(onClick = { errorMessage = null }) {
                        Text("OK")
                    }
                },
                title = {
                    Text("Session Creation Failed")
                },
                text = {
                    Text(message)
                }
            )
        }
    }

}
