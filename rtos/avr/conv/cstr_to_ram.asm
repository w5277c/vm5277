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

.IFNDEF CSTR_TO_RAM_NR
;-----------------------------------------------------------
CSTR_TO_RAM_NR:
;-----------------------------------------------------------
;Копируем строку из Flash в RAM (0 не копируем)
;IN: Z-src, X-dst, TEMP_L/H-макс. размер dst,
;0-конец строки
;OUT: X-адрес следующего байта(для записи 0)
;MOD:ACCUM_L,Z,TEMP_L/H
;-----------------------------------------------------------
_CSTR_TO_RAM__LOOP:
	LPM ACCUM_L,Z+
	CPI ACCUM_L,0x00
	BREQ _CSTR_TO_RAM__END
	ST X+,ACCUM_L
	SBIW TEMP_L,0x01
	BRNE _CSTR_TO_RAM__LOOP

_CSTR_TO_RAM__END:
	RET
.ENDIF

