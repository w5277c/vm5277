/*
 * Copyright 2026 konstantin@5277.ru
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

.IFNDEF Q7N8_TO_HUMAN
.include "math/mul8.asm"
.include "conv/num8_to_human.asm"
;-----------------------------------------------------------
Q7N8_TO_HUMAN:
;-----------------------------------------------------------
;Конвертируем q7.8 значение в читаемый вид
;Размер массива должен позволять вместить 7 знаков
;IN: ACCUM_L/H-16бит число, X-массив для записи
;OUT: ACCUM_L-количество записанных символов
;MOD: ACCUM_H/EL/EH,TEMP_EH/EL/H/L
;-----------------------------------------------------------
	PUSH RESULT

	LDI RESULT,0x00
	SBRS ACCUM_H,0x07
	RJMP _Q7N8_TO_HUMAN__POSITIVE
	LDI RESULT,'-'
	ST X+,RESULT
	COM ACCUM_L
	COM ACCUM_H
	ADD ACCUM_L,C0x01
	ADC ACCUM_H,C0x00
	LDI RESULT,0x01
_Q7N8_TO_HUMAN__POSITIVE:

	PUSH ACCUM_L
	MOV ACCUM_L,ACCUM_H
	MCALL NUM8_TO_HUMAN
	ADD RESULT,ACCUM_L
	LDI ACCUM_L,'.'
	ST X+,ACCUM_L
	POP ACCUM_L

	LDI ACCUM_H,0x64
	MCALL OS_MUL8
	CPI ACCUM_H,99
	BREQ PC+0x04
	LDI ACCUM_EL,0x80
	ADD ACCUM_L,ACCUM_EL
	ADC ACCUM_H,C0x00
	CPI ACCUM_H,0x0a
	BRCC _Q7N8_TO_HUMAN__SKIP_ZERO
	LDI ACCUM_L,'0'
	ST X+,ACCUM_L
_Q7N8_TO_HUMAN__SKIP_ZERO:
	MOV ACCUM_L,ACCUM_H
	MCALL NUM8_TO_HUMAN
	LDI ACCUM_L,0x03
	ADD ACCUM_L,RESULT

	POP RESULT
	RET
.ENDIF

