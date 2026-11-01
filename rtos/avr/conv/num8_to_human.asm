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

.IFNDEF NUM8_TO_HUMAN
.include "math/div8.asm"
.include "conv/_num_to_human.asm"
;-----------------------------------------------------------
NUM8_TO_HUMAN:
;-----------------------------------------------------------
;Конвертируем 8бит значение в читаемый вид
;Размер массива должен позволять вместить 5 знаков
;IN: ACCUM_L-8бит число, X-массив для записи
;OUT: ACCUM_L-количество записанных символов
;MOD: ACCUM_H,TEMP_EH/EL/H/L
;-----------------------------------------------------------
	PUSH RESULT

	LDI RESULT,0x00
_NUM8_TO_HUMAN__DIVLOOP:
	CP ACCUM_L,C0x00
	BRNE PC+0x01+_MCALL_SIZE
	MJMP _NUM_TO_HUMAN__DIVLOOP_DONE
	LDI ACCUM_H,0x0a
	MCALL OS_DIV8
	PUSH TEMP_L
	INC RESULT
	RJMP _NUM8_TO_HUMAN__DIVLOOP
.ENDIF

