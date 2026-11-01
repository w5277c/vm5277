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

.IFNDEF OS_RAM_COMPARE_NR
;-----------------------------------------------------------
OS_RAM_COMPARE_NR:
;-----------------------------------------------------------
;Копирование блока памяти SRC->DST
;IN: X-SRC адрес, Y-DST адрес TEMP_L/H-длина
;OUT:флаг Z-(true-идентичны)
;MOD: Y,X,ACCUM_L/H
;-----------------------------------------------------------
_OS_RAM_COMPARE__LOOP:
	LD ACCUM_L,X+
	LD ACCUM_H,Y+
	CP ACCUM_L,ACCUM_H
	BREQ PC+0x02
	RET
	SBIW TEMP_L,0x01
	BRNE _OS_RAM_COMPARE__LOOP
	RET
.ENDIF
