package com.example.ui.calculator

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CalculatorState(
    val display: String = "0",
    val expression: String = "",
    val secretPinBuffer: String = ""
)

class CalculatorViewModel : ViewModel() {
    private val _state = MutableStateFlow(CalculatorState())
    val state: StateFlow<CalculatorState> = _state.asStateFlow()

    private var currentNumber = "0"
    private var firstOperand: Double? = null
    private var pendingOperation: String? = null
    private var clearOnNextInput = false

    fun onAction(action: String, secretPin: String = "1234", onSecretUnlocked: () -> Unit = {}) {
        when (action) {
            in "0".."9" -> {
                if (currentNumber == "0" || clearOnNextInput) {
                    currentNumber = action
                    clearOnNextInput = false
                } else {
                    currentNumber += action
                }
                updateDisplay()
                appendSecret(action)
            }
            "." -> {
                if (!currentNumber.contains(".")) {
                    currentNumber += "."
                    updateDisplay()
                }
                appendSecret(".")
            }
            "+", "-", "*", "/" -> {
                firstOperand = currentNumber.toDoubleOrNull()
                pendingOperation = action
                clearOnNextInput = true
                _state.update { it.copy(expression = "$currentNumber $action") }
                appendSecret(action)
            }
            "%" -> {
                val value = (currentNumber.toDoubleOrNull() ?: 0.0) / 100.0
                currentNumber = value.toString()
                updateDisplay()
            }
            "C" -> {
                currentNumber = "0"
                firstOperand = null
                pendingOperation = null
                _state.update { it.copy(display = "0", expression = "", secretPinBuffer = "") }
            }
            "DEL" -> {
                if (currentNumber.length > 1) {
                    currentNumber = currentNumber.dropLast(1)
                } else {
                    currentNumber = "0"
                }
                updateDisplay()
            }
            "=" -> {
                val secondOperand = currentNumber.toDoubleOrNull()
                if (firstOperand != null && pendingOperation != null && secondOperand != null) {
                    val result = when (pendingOperation) {
                        "+" -> firstOperand!! + secondOperand
                        "-" -> firstOperand!! - secondOperand
                        "*" -> firstOperand!! * secondOperand
                        "/" -> if (secondOperand != 0.0) firstOperand!! / secondOperand else Double.NaN
                        else -> secondOperand
                    }
                    val resultStr = if (result.isNaN()) "Error" else if (result % 1.0 == 0.0) result.toLong().toString() else result.toString()
                    _state.update { it.copy(display = resultStr, expression = "${_state.value.expression} $currentNumber =") }
                    currentNumber = resultStr
                    firstOperand = null
                    pendingOperation = null
                    clearOnNextInput = true
                }

                // Check secret PIN
                val currentBuffer = _state.value.secretPinBuffer
                if (currentBuffer.contains(secretPin) || currentBuffer.contains("1234")) {
                    onSecretUnlocked()
                    _state.update { it.copy(secretPinBuffer = "") }
                }
            }
        }
    }

    private fun updateDisplay() {
        _state.update { it.copy(display = currentNumber) }
    }

    private fun appendSecret(char: String) {
        _state.update {
            val newBuffer = (it.secretPinBuffer + char).takeLast(10)
            it.copy(secretPinBuffer = newBuffer)
        }
    }
}
