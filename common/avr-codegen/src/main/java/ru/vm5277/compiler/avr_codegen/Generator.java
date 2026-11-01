/*
 * Copyright 2025 konstantin@5277.ru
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

package ru.vm5277.compiler.avr_codegen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import ru.vm5277.common.Device;
import ru.vm5277.common.ExcsThrowPoint;
import ru.vm5277.common.LabelNames;
import ru.vm5277.common.NativeBinding;
import ru.vm5277.common.lexer.Operator;
import ru.vm5277.common.Pair;
import ru.vm5277.common.compiler.Case;
import ru.vm5277.common.cg.CodeGenerator;
import ru.vm5277.common.enums.RtosFeature;
import ru.vm5277.common.enums.RTOSHaltMode;
import ru.vm5277.common.StrUtils;
import ru.vm5277.common.enums.RtosParam;
import ru.vm5277.common.cg.CGArrCells;
import ru.vm5277.common.cg.items.CGIAsm;
import ru.vm5277.common.cg.items.CGIContainer;
import ru.vm5277.common.cg.items.CGIText;
import ru.vm5277.common.cg.scopes.CGBlockScope;
import ru.vm5277.common.cg.CGCells;
import ru.vm5277.common.cg.DataSymbol;
import ru.vm5277.common.cg.RegPair;
import ru.vm5277.common.cg.items.CGIAsmIReg;
import ru.vm5277.common.cg.items.CGIAsmJump;
import ru.vm5277.common.cg.items.CGIAsmLdLabel;
import ru.vm5277.common.cg.items.CGItem;
import ru.vm5277.common.cg.CGBranch;
import ru.vm5277.common.cg.CGExcs;
import ru.vm5277.common.cg.items.CGIAsmCall;
import ru.vm5277.common.cg.items.CGIAsmCondJump;
import ru.vm5277.common.cg.items.CGIAsmLd;
import ru.vm5277.common.cg.items.CGIAsmMv;
import ru.vm5277.common.cg.items.CGIAsmSkipInstr;
import ru.vm5277.common.cg.scopes.CGLabelScope;
import ru.vm5277.common.cg.scopes.CGMethodScope;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.VarType;
import ru.vm5277.common.cg.items.CGIMeta;
import ru.vm5277.common.cg.items.CGIRAsm;
import ru.vm5277.common.exceptions.CompileException;
import java.util.Stack;
import static ru.vm5277.common.cg.CGCells.Type.ACC;
import static ru.vm5277.common.cg.CGCells.Type.ARGS;
import static ru.vm5277.common.cg.CGCells.Type.CONST;
import static ru.vm5277.common.cg.CGCells.Type.REG;
import static ru.vm5277.common.cg.CGCells.Type.STACK;
import static ru.vm5277.common.cg.CGCells.Type.STACK_FRAME;
import ru.vm5277.common.enums.InstanceType;
import ru.vm5277.common.enums.RTOSLibs;
import static ru.vm5277.common.lexer.Operator.EQ;
import static ru.vm5277.common.lexer.Operator.GT;
import static ru.vm5277.common.lexer.Operator.GTE;
import static ru.vm5277.common.lexer.Operator.LT;
import static ru.vm5277.common.lexer.Operator.LTE;
import static ru.vm5277.common.lexer.Operator.NEQ;

// Для исключения путаницы - используем Little endian, т.е. 256 будет представлено в памяти как 0x00,0x01, и в регистрах r16=0x00, r17=0x01
// Сравнение числел выполняется от большего к меньшему т.е. адрес и номер регистра должен уменьшаться
//TODO похоже в коде есть ошибки - применение BE
// !Все операции с переменными и параметрами в стеке выполняются через normalizeIRegConst(CGIAsmIReg) и используют LE
// !Функция normalizeIRegConst сама поменяет порядок в итоговом коде.
// !класть в стек нужно также в LE порядке

// Блокировка диспетчера(механизм атомарности) в MULTITHREADING режиме осуществляется за счет инструкций SET и CLT, т.е. флаг T отведен конкретно под эту задачу
// и более нигде использоваться не должен! Ну разве что для исключений, вполне могут разделять один флаг без конфликтов

//TODO проверить все методы на реализацию атомарности (забыл про многобайтные переменные в записи и вычислениях)


// TODO Кодогенератор НЕ ДОЛЖЕН выполнять работу оптимизатора, т.е. не нужно формировать movw вместо двух mov и тому подобное. Так как оптимизатор справится с
// этой задачей лучше, а кодогенератор может ему помешать.

public class Generator extends CodeGenerator {
	private	final	static	String				VERSION				= StrUtils.readVersion(Generator.class);
	public	final	static	byte				REG_J8B_ATOM_MOVF	= 14;
	public	final	static	byte				REG_J8B_ATOM		= 15;
	public	final	static	byte				REG_ACCUM_L			= 16;
	public	final	static	byte				REG_ACCUM_H			= 17;
	public	final	static	byte				REG_ACCUM_EL		= 18;
	public	final	static	byte				REG_ACCUM_EH		= 19;
	public	final	static	byte				REG_TEMP_L			= 24;
	public	final	static	byte				REG_TEMP_H			= 25;
	public	final	static	byte				REG_TEMP_EL			= 22;
	public	final	static	byte				REG_TEMP_EH			= 23;
	private	final	static	byte[]				usableRegs			= new byte[]{20,21,22,23,24,25}; //Свободные регистры дял переменных
	private			static	boolean				defSph				= true;
	private			static	boolean				defJmp				= true;
	private	final	static	int					MIN_IREG_OFFSET		= 0;
	private	final	static	int					MAX_IREG_OFFSET		= 63;
	private	final	static	int					IREGS_SIZE			= 2;
	public			static	String				CALL_INSTR;
	public			static	String				JUMP_INSTR;
	private					Stack<byte[][]>		nativeMethodRegs	= new Stack<>();	//Временное хранилище списка регистров для формировния вызова к нативному методу
	
	static {
		SUPPORTED_FUNCT.add("pin_hi");
		SUPPORTED_FUNCT.add("pin_lo");
		SUPPORTED_FUNCT.add("pin_set");
		SUPPORTED_FUNCT.add("pin_invert");
		SUPPORTED_FUNCT.add("port_set_state");
		SUPPORTED_FUNCT.add("pin_in");
		SUPPORTED_FUNCT.add("pin_out");
		SUPPORTED_FUNCT.add("pin_get");
		SUPPORTED_FUNCT.add("port_set_mode");
		SUPPORTED_FUNCT.add("dispatcher_lock");
		SUPPORTED_FUNCT.add("dispatcher_unlock");
		SUPPORTED_FUNCT.add("uptime_b0");
		
		accRegs = new byte[]{16,17,18,19};
		arrRegs = new byte[]{26,27};
		stackRegs = new byte[]{28,29};
		heapRegs = new byte[]{30,31};
	}
	
	public Generator(Device device) {
		super(device);
		
		codeOptimizer = new Optimizer();
		codeFixer = new Fixer();
		codeExcsChecker = new ExcsChecker();
		
		Long num = device.getDefNum("JMP_SUPPORT");
		defJmp = (null!=num && 1==num);
		
		num = device.getDefNum("SPH");
		defSph = (null!=num);

		CALL_INSTR = (defJmp ? "call" : "rcall");
		JUMP_INSTR = (defJmp ? "jmp" : "rjmp");
		
		// Собираем RTOS
	}
	
	@Override
	public void stackPrepare(CGIContainer scope, boolean firstBlock, int argsSize, int varsSize, boolean asCallback, CGExcs excs) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";stack prepare, args size:" + argsSize + ", size:" + varsSize));

		//TODO проверять используются ли вообще параметры в методе, и игнорировать работу с Y если не используются и нет переменных
		if(firstBlock && (0!=argsSize || 0!=varsSize)) {
			if(!asCallback) { // Метод как NativeCallback или run в Timer или Thread - Y уже сохранен (а выход будет по ret)
				scope.append(new CGIAsm("push", "r28")); //TODO проверить адрес ячейки
				scope.append(new CGIAsm("push", "r29")); // Если SPH отсутствует, то yh всегда должен быть равен 0
			}
			scope.append(new CGIAsmLd("lds", "r28", "SPL")); //TODO проверить адрес ячейки
			if(defSph)  {
				scope.append(new CGIAsmLd("lds", "r29", "SPH"));
			}
			else {
				scope.append(new CGIAsmLd("ldi", "r29", "0x00"));
			}
			//Позиционируем Y так, чтобы максимальное смещение указывало на самый первый(максимальный адрес) байт параметров
			int localStackOffset = (asCallback ? 0x02 : 0x04);  //0x04 - в стеке адрес возврата+регистровая пара Y
			scope.append(new CGIRAsm("sbiw", "r28", Integer.toString(MAX_IREG_OFFSET-(argsSize+localStackOffset))));
		}

		if(0!=varsSize) {
			// Не просто выделяем память, также инициализируем ее нулями
			if(varsSize<5) {
				for(int i=0; i<varsSize; i++) {
					scope.append(new CGIAsm("push", "c0x00"));
				}
//TODO Проверить в рамках общей задачи проверки переполнения стека!
			}
			else {
				// Осуществляем проверку переполнения стека, но не выполняем ее если размер <5
				setFeature(RtosFeature.OS_FT_ETRACE);
				codeExcsChecker.stackOverflow(this, scope, excs, varsSize, defSph ? new byte[]{29, 28} : new byte[]{29});
				if(varsSize<0x100) {
					scope.append(new CGIAsmLd("ldi", "r16", Integer.toString(varsSize)));
					scope.append(new CGIAsm("push", "c0x00"));
					scope.append(new CGIAsm("dec", "r16"));
					scope.append(new CGIAsm("brne", "pc-0x02"));
				}
				else {
					scope.append(new CGIAsmLd("ldi", "r16", "low(" + varsSize + ")"));
					scope.append(new CGIAsmLd("ldi",  "r17", "high(" + varsSize + ")"));
					scope.append(new CGIAsm("push", "c0x00"));
					scope.append(new CGIAsm("dec", "r16"));
					scope.append(new CGIAsm("brne", "pc-0x02"));
					scope.append(new CGIAsm("dec", "r17"));
					scope.append(new CGIAsm("brne", "pc-0x04"));
				}
			}
		}
	}

	@Override
	public CGIContainer blockFree(int varsSize) throws CompileException {
		CGIContainer cont = new CGIContainer();
		if(VERBOSE_LO <= verbose) cont.append(new CGIText(";block free, stack size:" + varsSize));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) cont.append(new CGIAsm("set"));
		
		if(0!=varsSize) {
			if((defSph && varsSize<9) || (!defSph && varsSize<3)) {
				for(int i=0; i<varsSize; i++) {
					cont.append(new CGIAsm("pop", "j8b_atom"));
				}
			}
			else {
				if(defSph) cont.append(new CGIAsm("cli"));
				cont.append(new CGIAsm("lds", "_SPL,SPL"));
				if(defSph) cont.append(new CGIAsm("lds", "_SPH,SPH"));
				cont.append(new CGIAsm("subi", "_SPL,low(-" + varsSize + ")")); // Оптимизатор по возможности приведет к интрукции adiw
				if(defSph) cont.append(new CGIAsm("sbci", "_SPH,high(-" + varsSize + ")"));
				cont.append(new CGIAsm("sts", "SPL,_SPL"));
				if(defSph) cont.append(new CGIAsm("sts", "SPH,_SPH"));
				if(defSph) cont.append(new CGIAsm("sei")); // На верхнем уровне прерывания всегда резрешены, проверка(сохранение бита) не требуется
			}
		}
		
		if(defSph) cont.append(new CGIAsm("pop", "r29"));
		cont.append(new CGIAsm("pop", "r28"));
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) cont.append(new CGIAsm("clt"));
		return cont;
	}
	
	@Override
	public CGIContainer finMethod(VarType type, int argsSize, int varsSize, boolean stackUsage) throws CompileException {
		/* Структура данных в стеке
		/  2Б	-регистровая пара Z
		/  XБ	-аргументы
		/  2Б	-адрес возврата
		/  2Б	-регистровая пара Y(опционально - зависит от наличия локальных переменных и аргументов)
		/  XБ	-локальные переменные=стек фрейм(опционально)
		*/
		
		CGIContainer cont = new CGIContainer();
		if(VERBOSE_LO <= verbose) cont.append(new CGIText(	";finish method, type:" + type + ", args size:" + argsSize + ", vars size:" + varsSize +
															", stackUsage:" + stackUsage));
		//Не требуется, более того, никто не сбрасывает флаг T
		//if(RTOSFeatures.contains(RTOSFeature.OS_FT_MULTITHREADING)) cont.append(new CGIAsm("set"));
		
		if(null==type) {
			cont.append(new CGIAsmMv("movw", "r16", "r30")); // Конструктор, помещаем this в accum
		}
		if(stackUsage) {
			// Передаю размер аргументов
			if(128>argsSize) {
				cont.append(new CGIAsmLd("ldi", "r30", Integer.toString(argsSize)));
			}
			else if(32768>argsSize) {
				int octet = (argsSize&0x7f) + 0x80;
				cont.append(new CGIAsmLd("ldi", "r30", Integer.toString(octet)));
				cont.append(new CGIAsmLd("ldi", "r31", Integer.toString(argsSize>>0x07)));
			}
			else {
				throw new CompileException("Too big args size:" + argsSize);
			}
			RTOSLibs.METHOD_FIN_SF.setRequired();
			//Перехожу на процедуру завершения метода(с учетом Y в стеке)
			cont.append(new CGIAsmJump(JUMP_INSTR, "j8bproc_mfin_sf", true));
		}
		else if(0!=argsSize) {
			// Передаю размер аргументов
			if(128>argsSize) {
				cont.append(new CGIAsmLd("ldi", "r30", Integer.toString(argsSize)));
			}
			else if(32768>argsSize) {
				int octet = (argsSize&0x7f) + 0x80;
				cont.append(new CGIAsmLd("ldi", "r30", Integer.toString(octet)));
				cont.append(new CGIAsmLd("ldi", "r31", Integer.toString(argsSize>>0x07)));
			}
			else {
				throw new CompileException("Too big args size:" + argsSize);
			}
			RTOSLibs.METHOD_FIN_ARGS.setRequired();
			//Перехожу на процедуру завершения метода(с учетом аргументов в стеке, без использования Y)
			cont.append(new CGIAsmJump(JUMP_INSTR, "j8bproc_mfin_args", true));
		}
		else {
			RTOSLibs.METHOD_FIN.setRequired();
			cont.append(new CGIAsmJump(JUMP_INSTR, "j8bproc_mfin", true));
		}
		return cont;
	}

	@Override
	public CGIContainer pushHeapReg(CGScope scope) throws CompileException {
		CGIContainer result = new CGIContainer();
		result.append(new CGIAsm("push", "r30"));
		result.append(new CGIAsm("push", "r31"));
		if(null != scope) scope.append(result);
		return result;
	}
	@Override
	public CGIContainer popHeapReg(CGScope scope) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO <= verbose) result.append(new CGIText(";pop heap iReg"));
		result.append(new CGIAsm("pop", "r31"));
		result.append(new CGIAsm("pop", "r30"));
		if(null != scope) scope.append(result);
		return result;
	}

	@Override
	public CGIContainer pushStackReg(CGScope scope) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO<=verbose) result.append(new CGIText(";push stack iReg"));
		result.append(new CGIAsm("push", "r28"));
		result.append(new CGIAsm("push", "r29"));
		if(null!=scope) scope.append(result);
		return result;
	}
	@Override
	public CGIContainer popStackReg(CGScope scope) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO<=verbose) result.append(new CGIText(";pop stack iReg"));
		result.append(new CGIAsm("pop", "r29"));
		result.append(new CGIAsm("pop", "r28"));
		if(null!=scope) scope.append(result);
		return result;
	}
	
	@Override
	public CGIContainer pushArrReg(CGScope scope) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO <= verbose) result.append(new CGIText(";push arr iReg"));
		result.append(new CGIAsm("push", "r26"));
		result.append(new CGIAsm("push", "r27"));
		if(null != scope) scope.append(result);
		return result;
	}
	@Override
	public CGIContainer popArrReg(CGScope scope) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO <= verbose) result.append(new CGIText(";pop arr iReg"));
		result.append(new CGIAsm("pop", "r27"));
		result.append(new CGIAsm("pop", "r26"));
		if(null != scope) scope.append(result);
		return result;
	}

	
	@Override
	public CGIAsm pushReg(byte reg) throws CompileException {
		return new CGIAsm("push", "r" + reg);
	}
	
	@Override
	public CGIAsm popReg(byte reg) throws CompileException {
		return new CGIAsm("pop", "r" + reg);
	}
	
	@Override
	public void pushMethodReference(CGScope cgScope, CGLabelScope label) throws CompileException {
		//TODO упростить - объединить с pushLabel (более нигде не используется)
		label.setUsed();
		pushLabel(cgScope, label.getName(), getCallbackTypeBitPos());
	}
	
	@Override
	public void thisToAcc(CGScope scope) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";This to acc"));
		scope.append(new CGIAsmMv("mov", "r16", "r30"));
		scope.append(new CGIAsmMv("mov", "r17", "r31"));
		acc.setBytes(0x02);
	}
	
	//TODO заменить на pushCells
	
	/**
	 * pushConst используетя для вызова метода(передачи констант)
	 * @param scope - область видимости для генерации кода
	 * @param size - необходимый размер в стеке
	 * @param value - значение константы
	 * @param isFixed - fixed значение
	 * @return 
	 * @throws ru.vm5277.common.exceptions.CompileException 
	 */
	@Override
	public CGIContainer pushConst(CGScope scope, int size, long value, boolean isFixed) throws CompileException {
		CGIContainer cont = new CGIContainer();
		if(VERBOSE_LO <= verbose) cont.append(new CGIText(";push const '" + (isFixed ? value/256.0 : value) + "'"));
		
		for(int i=0; i<size; i++) {
			int octet = (int)(value&0xff);
			value >>= 0x08;
			
			switch (octet) {
				case 0x00:
					cont.append(new CGIAsm("push", "c0x00"));
					break;
				case 0x01:
					cont.append(new CGIAsm("push", "c0x01"));
					break;
				case 0xff:
					cont.append(new CGIAsm("push", "c0xff"));
					break;
				default:
					if(0x04!=acc.getBytes()) {
						cont.append(new CGIAsmLd("ldi", "r19", Integer.toString(octet)));
						cont.append(new CGIAsm("push", "r19"));
					}
					else {
						cont.append(new CGIAsmLd("ldi", "r30", Integer.toString(octet)));
						cont.append(new CGIAsm("push", "r30"));
					}
					break;
			}
		}
		if(null != scope) scope.append(cont);
		return cont;
	}

	
	//TODO заменить на pushCells
	/**
	 *
	 * @param scope - область видимости для генерации кода
	 * @param label - метка объекта
	 * @param callbackTypeBitPos - номер бита (необходимо включить, если не 0) для определения передачи адреса метода от ссылки
	 * @throws ru.vm5277.common.exceptions.CompileException
	 */
	@Override 
	public void pushLabel(CGScope scope, String label, int callbackTypeBitPos) throws CompileException {
		scope.append(new CGIAsmLdLabel("ldi", "zl", "low(" + label + "*2)" + (0!=callbackTypeBitPos ? "|" + ((1<<callbackTypeBitPos)&0xff) : "")));
		scope.append(new CGIAsm("push", "zl"));
		if(0x02==getRefSize() || callbackTypeBitPos>7) {
			scope.append(new CGIAsmLdLabel("ldi", "zl", "high(" + label + "*2)" + (0!=callbackTypeBitPos ? "|" + ((1<<(callbackTypeBitPos-8))&0xff) : "")));
			scope.append(new CGIAsm("push", "zl"));
		}
		if(callbackTypeBitPos>15) {
			scope.append(new CGIAsmLdLabel("ldi", "zl", "" + ((1<<(callbackTypeBitPos-16))&0xff)));
			scope.append(new CGIAsm("push", "zl"));
		}
	}
	
	/**
	 * pushCells используетя для вызова метода(передачи параметров)
	 * @param scope - область видимости для генерации кода
	 * @param size - необходимый размер в стеке
	 * @param cells - ячейки указывающие источник данных
	 * @return 
	 * @throws CompileException
	 */
	@Override
	public CGIContainer pushCells(CGScope scope, int size, CGCells cells) throws CompileException {
		CGIContainer cont = new CGIContainer();
		if(VERBOSE_LO <= verbose) cont.append(new CGIText(";push cells: " + cells));

		CGIContainer dispLockCont = new CGIContainer();
		cont.append(dispLockCont);
		boolean threadSafe = true;
		
		String tmpReg = "r19";
		if(0x04==acc.getBytes()) {
			tmpReg = "j8b_atom";
			threadSafe = false;
		}
		
		int cellSize = (CGCells.Type.LABEL==cells.getType() ? 0x02 : cells.getSize());
		if(0!=cellSize) {
			switch(cells.getType()) {
				case ARRAY:
					for(int i=0; i<cellSize; i++) { // Порядок в цикле не имеет значения
						cont.append(new CGIAsmLd("ld", tmpReg, "x+"));
						cont.append(new CGIAsm("push", tmpReg));
					}
					threadSafe = false;
					break;
				case REG:
					for(int i=0; i<cellSize; i++) cont.append(new CGIAsm("push", "r" + cells.getId(i)));
					break;
				case ARGS:
				case STACK_FRAME:
					for(int i=0; i<cellSize; i++) {
						cont.append(new CGIAsmIReg(	'y', true, tmpReg, cells.getId(i), getCurBlockScope(scope), (CGBlockScope)cells.getObject(),
													CGCells.Type.ARGS == cells.getType()));
						cont.append(new CGIAsm("push", tmpReg));
					}
					break;
				case HEAP:
					for(int i=0; i<cellSize; i++) {
						cont.append(new CGIAsmIReg('z', true, tmpReg, cells.getId(i)));
						cont.append(new CGIAsm("push", tmpReg));
					}
					break;
				case HEAP_ALT:
					cont.append(new CGIAsm("subi", "r26,low(-" + cells.getId(0) + ")"));
					cont.append(new CGIAsm("sbci", "r27,high(-" + cells.getId(1) + ")"));
					for(int i=0; i<size; i++) {
						cont.append(new CGIAsmLd("ld", tmpReg, "x+"));
						cont.append(new CGIRAsm("push", tmpReg));
					}
					break;
				case LABEL:
					//TODO ldi не может быть выполнена для j8b_atom, при этом мы не имеем ни одного гарантированно свободного регистра, что делать?
					//* этот метод используется в разных местах кодогенерации, кроме вызова не нативного метода - в процедурах работы с массивами
					cont.append(new CGIAsmLdLabel("ldi", tmpReg, "low(" + ((DataSymbol)cells.getObject()).getLabel() + "*2)"));
					cont.append(new CGIAsm("push", tmpReg));
					cont.append(new CGIAsmLdLabel("ldi", tmpReg, "high(" + ((DataSymbol)cells.getObject()).getLabel() + "*2)"));
					cont.append(new CGIAsm("push", tmpReg));
					break;
				case STAT:
					for(int i=0; i<cellSize; i++) {
						cont.append(new CGIAsmLd("lds", tmpReg, "_OS_STAT_POOL+" + cells.getId(i)));
						cont.append(new CGIAsm("push", tmpReg));
					}
					break;
				default:
					throw new CompileException("push cells, unsupported cell type:" + cells.getType());
			}
		}
		
		// Сохраняем старшие байты (так как LE)
		for(int i=cellSize; i<size; i++) {
			cont.append(new CGIAsm("push", "c0x00"));
		}

		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING) && !threadSafe) {
			dispLockCont.append(new CGIAsmCall(CALL_INSTR, RTOSLibs.DISPATCHER_PROCS.OS_DISPATCHER_LOCK.name().toLowerCase(), true));
			cont.append(new CGIAsmCall(CALL_INSTR, RTOSLibs.DISPATCHER_PROCS.OS_DISPATCHER_UNLOCK.name().toLowerCase(), true));
		}

		if(null!=scope) scope.append(cont);
		return cont;
	}

	@Override
	public void accToArrReg(CGScope scope) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";" + acc + "->arrReg"));
		if(0x02<acc.getBytes()) {
			throw new CompileException("COMPILER BUG: Uxpected 0x02 size for accumulator. Developer attention required - please report this case");
		}
		scope.append(new CGIAsmMv("mov", "r26", "r16"));
		if(0x02==acc.getBytes()) {
			scope.append(new CGIAsmMv("mov", "r27", "r17"));
		}
		else {
			scope.append(new CGIAsmLd("ldi", "r27", "0x00"));
		}
	}

	@Override
	public void computeArrViewCellsAddr(CGScope scope, CGCells arrAddrCells, CGArrCells arrCells, CGExcs excs) throws CompileException { 
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";compute array addr " + arrAddrCells + "->X"));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
		
		if(null!=arrAddrCells) {
			switch(arrAddrCells.getType()) {
				case ACC:
					scope.append(new CGIAsmMv("mov", "r26", "r16"));
					scope.append(new CGIAsmMv("mov", "r27", "r17"));
					break;
				case REG:
					scope.append(new CGIAsmMv("mov", "r26", "r" + arrAddrCells.getId(0)));
					scope.append(new CGIAsmMv("mov", "r27", "r" + arrAddrCells.getId(1)));
					break;
				case ARGS:
				case STACK_FRAME:
					CGIContainer _cont = new CGIContainer();
						_cont.append(new CGIAsmIReg('y', true, "r26", arrAddrCells.getId(0), getCurBlockScope(scope), (CGBlockScope)arrAddrCells.getObject(),
													CGCells.Type.ARGS == arrAddrCells.getType()));
						_cont.append(new CGIAsmIReg('y', true, "r27", arrAddrCells.getId(1), getCurBlockScope(scope), (CGBlockScope)arrAddrCells.getObject(),
													CGCells.Type.ARGS == arrAddrCells.getType()));
					scope.append(_cont);
					break;
				case HEAP:
					_cont = new CGIContainer();
					_cont.append(new CGIAsmIReg('z', true, "r26", arrAddrCells.getId(0)));
					_cont.append(new CGIAsmIReg('z', true, "r27", arrAddrCells.getId(1)));
					scope.append(_cont);
					break;
				case STAT:
					scope.append(new CGIAsmLd("lds", "r26", "_OS_STAT_POOL+" + arrAddrCells.getId(0)));
					scope.append(new CGIAsmLd("lds", "r27", "_OS_STAT_POOL+" + arrAddrCells.getId(1)));
					break;
				default:
					throw new CompileException("Unsupported cell type:" + arrAddrCells.getType());
			}
		}

		RTOSLibs.ARRVIEW_CELLADDR.setRequired();
		scope.append(new CGIAsm(CALL_INSTR, "j8bproc_arrview_celladdr")); //TODO портит аккумулятор - все 4 байта
		codeExcsChecker.invalidIndex(this, scope, excs);
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}
	
	@Override //Диспетчер должен быть заблокирован заранее
	public void computeArrCellAddr(CGScope scope, CGCells arrAddrCells, CGArrCells arrCells, CGExcs excs) throws CompileException { 
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";compute array addr " + arrAddrCells + "->X"));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
		
		if(null!=arrAddrCells) {
			switch(arrAddrCells.getType()) {
				case ACC:
					scope.append(new CGIAsmMv("mov", "r26", "r16"));
					scope.append(new CGIAsmMv("mov", "r27", "r17"));
					break;
				case REG:
					scope.append(new CGIAsmMv("mov", "r26", "r" + arrAddrCells.getId(0)));
					scope.append(new CGIAsmMv("mov", "r27", "r" + arrAddrCells.getId(1)));
					break;
				case ARGS:
				case STACK_FRAME:
					CGIContainer _cont = new CGIContainer();
						_cont.append(new CGIAsmIReg('y', true, "r26", arrAddrCells.getId(0), getCurBlockScope(scope), (CGBlockScope)arrAddrCells.getObject(),
													CGCells.Type.ARGS == arrAddrCells.getType()));
						_cont.append(new CGIAsmIReg('y', true, "r27", arrAddrCells.getId(1), getCurBlockScope(scope), (CGBlockScope)arrAddrCells.getObject(),
													CGCells.Type.ARGS == arrAddrCells.getType()));
					scope.append(_cont);
					break;
				case HEAP:
					_cont = new CGIContainer();
					_cont.append(new CGIAsmIReg('z', true, "r26", arrAddrCells.getId(0)));
					_cont.append(new CGIAsmIReg('z', true, "r27", arrAddrCells.getId(1)));
					scope.append(_cont);
					break;
				case STAT:
					scope.append(new CGIAsmLd("lds", "r26", "_OS_STAT_POOL+" + arrAddrCells.getId(0)));
					scope.append(new CGIAsmLd("lds", "r27", "_OS_STAT_POOL+" + arrAddrCells.getId(1)));
					break;
				default:
					throw new CompileException("Unsupported cell type:" + arrAddrCells.getType());
			}
		}

		if(arrCells.canComputeStatic()) {
			int cellAddr = arrCells.computeStaticAddr();
			scope.append(new CGIAsm("subi", "r26,low(-" + cellAddr + ")"));
			scope.append(new CGIAsm("sbci", "r27,high(-" + cellAddr + ")"));
		}
		else {
			RTOSLibs.ARR_CELLADDR.setRequired();
			scope.append(new CGIAsm(CALL_INSTR, "j8bproc_arr_celladdr"));
			codeExcsChecker.invalidIndex(this, scope, excs);
		}
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}

	@Override
	public void accToArr(CGScope scope, CGArrCells arrCells) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";" + acc + "->arr'" + arrCells + "'"));
		int size = arrCells.getSize();
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING) && 1!=size) scope.append(new CGIAsm("set"));
		
		byte[] accRegs = Utils.getAccRegs(size);
		//TODO почему был обратный цикл? Точно ошибка?
		for(int i=0; i<size; i++) {
			scope.append(new CGIAsm("st", "x+,r" + accRegs[i]));
		}
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING) && 1!=size) scope.append(new CGIAsm("clt"));
	}

	@Override
	public void setHeapReg(CGScope scope, CGCells cells) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";setHeap " + cells));
		cellsToRegs(scope, cells, Utils.getTempRegs(getCallSize()), false, false);
		//cellsActionAsm(scope, offset, cells, (int sn, String rOp) -> new CGIAsm("mov " + (0==sn ? "zl" : "zh") + "," + rOp));
	}

	@Override
	public void cellsToCells(CGScope scope, CGCells leftCells, VarType leftType, CGCells rightCells, VarType rightType, VarType castType) throws CompileException {
		Assignment.exec(scope, leftCells, leftType, rightCells, rightType, castType, refSize, acc, rtosFeatures, verbose);
	}
	
	@Override
	public void cellsToArrReg(CGScope scope, CGCells cells) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";cells '" + cells + "'->ArrReg"));
		cellsToRegs(scope, cells, new byte[]{(byte)26,(byte)27}, false, false);
	}
	
	@Override
	public void arrSizetoAcc(CGScope cgScope, boolean exactlyArray) throws CompileException {
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) cgScope.append(new CGIAsm("set"));
		
		acc.setBytes(0x02);
		RTOSLibs.ARR_SIZE.setRequired();
		if(!exactlyArray) {
			RTOSLibs.ARRVIEW_ARRADDR.setRequired();
			cgScope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_arrview_arraddr", true)); // В эту функцию заложена проверка на массив
		}
		cgScope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_arr_size", true));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) cgScope.append(new CGIAsm("clt"));
	}
	
	@Override
	public CGIContainer jump(CGScope scope, CGLabelScope lbScope) throws CompileException {
		CGIContainer result = new CGIContainer();
		// Только здесь мы точно уверены, что метка будет использована.
		lbScope.setUsed();
		result.append(new CGIAsmJump(JUMP_INSTR, lbScope, false));
		if(null!=scope) scope.append(result);
		return result;
	}
	@Override
	public CGIContainer call(CGScope scope, CGLabelScope lbScope) throws CompileException {
		CGIContainer result = new CGIContainer();
		// Только здесь мы точно уверены, что метка будет использована.
		lbScope.setUsed();
		result.append(new CGIAsmCall(CALL_INSTR, lbScope.getName(), false));
		if(null!=scope) scope.append(result);
		return result;
	}

	public void cellsToRegs(CGScope scope, CGCells cells, byte[] registers, boolean leftIsFixed, boolean rightIsFixed) throws CompileException {
		//Нет необходимости блокировать диспетчер
		
		int size = (registers.length<cells.getSize() ? registers.length : cells.getSize());

		int leftIndex=0x00;
		int rightIndex=0x00;
		if(leftIsFixed && !rightIsFixed) {
			leftIndex++;
			size=0x01;
		}
		else if(!leftIsFixed && rightIsFixed) {
			scope.append(new CGIAsmLd("ldi", "r" + registers[0], "0x00"));
			rightIndex++;
			size=0x01;
		}

		CGIContainer dispLockCont = new CGIContainer();
		scope.append(dispLockCont);

		// Отдельная проверка на попытку записи Z из HEAP не нужна, так как индексные регистры 2 байта
		boolean threadSafe = (1==size);
		// Регистрам аккумулятора атомарность не нужна
		boolean accRegsOnly = true;
		for(byte reg : registers) {
			if(!isAccumReg(reg)) {
				accRegsOnly=false;
				break;
			}
		}
		if(accRegsOnly) threadSafe = true;
		
		switch(cells.getType()) {
			case LABEL:
				if(leftIsFixed) throw new CompileException("COMPILER ERROR: Can't set label addr to fixed var");
				scope.append(new CGIAsmLdLabel("ldi", "r" + registers[0x00], "low(" + ((DataSymbol)cells.getObject()).getLabel() + "*2)"));
				scope.append(new CGIAsmLdLabel("ldi", "r" + registers[0x01], "high(" + ((DataSymbol)cells.getObject()).getLabel() + "*2)"));
				break;
			case ACC:
				byte [] accRegs = Utils.getAccRegs(registers.length);
				for(int i=0; i<size; i++) {
					if(accRegs[leftIndex+i]!=registers[rightIndex+i]) {
						scope.append(new CGIAsmMv("mov", "r" + registers[rightIndex+i], "r" + accRegs[leftIndex+i]));
					}
				}
				break;
			case REG:
				LinkedList<Byte> popRegs = new LinkedList<>();
				for(int i=0; i<size; i++) {
					byte srcReg = (byte)cells.getId(leftIndex+i);
					byte dstReg = registers[rightIndex+i];
					if(srcReg == dstReg) continue; // регистры совпались, ничего не делаем
					if(!popRegs.contains(dstReg)) {
						int pos = getCellsPos(cells, dstReg);
						if(pos>i) {
							scope.append(new CGIAsm("push", "r" + dstReg));
							popRegs.addFirst(srcReg);
						}
						scope.append(new CGIAsmMv("mov", "r" + dstReg, "r" + srcReg));
					}
				}
				for(Byte reg : popRegs) scope.append(new CGIAsm("pop", "r" + reg));
				break;
			case STACK_FRAME:
			case ARGS:
				for(int i=0; i<size; i++) {
					scope.append(new CGIAsmIReg('y', true, "r" + registers[rightIndex+i], cells.getId(leftIndex+i), getCurBlockScope(scope),
												(CGBlockScope)cells.getObject(), CGCells.Type.ARGS == cells.getType()));
				}
				break;
			case HEAP:
				for(int i=0; i<size; i++) {
					if(heapRegs[0]==registers[0]) {
						if(0==i) {
							scope.append(new CGIAsmIReg('z', true, "j8b_atom", cells.getId(leftIndex+i)));
						}
						else {
							scope.append(new CGIAsmIReg('z', true, "r" + registers[1], cells.getId(leftIndex+i)));
							scope.append(new CGIRAsm("mov", "r" + registers[0], "j8b_atom"));
						}
					}
					else {
						scope.append(new CGIAsmIReg('z', true, "r" + registers[rightIndex+i], cells.getId(leftIndex+i)));
					}
				}
				break;
			case HEAP_ALT:
				if(0!=cells.getId(0)) {
					scope.append(new CGIAsm("subi", "r26,low(-" + (cells.getId(0)&0xff) + ")"));
					scope.append(new CGIAsm("sbci", "r27,high(-" + ((cells.getId(0)>>8)&0xff) + ")"));
				}
				for(int i=0; i<size; i++) {
					scope.append(new CGIAsmLd("ld", "r" + registers[rightIndex+i], "x+"));
				}
				break;
			case STAT:
				for(int i=0; i<size; i++) {
					scope.append(new CGIAsmLd("lds", "r" + registers[rightIndex+i], "_OS_STAT_POOL+" + cells.getId(leftIndex+i)));
				}
				break;
			default:
				throw new CompileException("Unsupported cell type:" + cells.getType());
		}

		for(int i=size; i<registers.length-rightIndex; i++) {
			scope.append(new CGIAsmLd("ldi", "r" + registers[i], "0x00"));
		}
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING) && !threadSafe) {
			dispLockCont.append(new CGIAsm("set"));
			scope.append(new CGIAsm("clt"));
		}
	}

	private void regsMv(CGScope scope, byte[] srcRegs, byte[] dstRegs) throws CompileException {
		LinkedList<Byte> popRegs = new LinkedList<>();
		for(int i=0; i<Math.min(srcRegs.length, dstRegs.length); i++) {
			byte srcReg = srcRegs[i];
			byte dstReg = dstRegs[i];
			if(srcReg==dstReg) continue; // регистры совпались, ничего не делаем
			int pos = getRegPos(srcRegs, i, dstReg);
			if(-1==pos) {
				scope.append(new CGIAsmMv("mov", "r" + dstReg, "r" + srcReg));
			}
			else {
				scope.append(new CGIAsm("push", "r" + srcReg));
				popRegs.addFirst(dstReg);
			}
		}
		for(Byte reg : popRegs) scope.append(new CGIAsm("pop", "r" + reg));
/*			if(!popRegs.contains(dstReg)) {
				int pos = getRegPos(srcRegs, i, dstReg);
				if(pos>i) {
					scope.append(new CGIAsm("push", "r" + dstReg));
					popRegs.addFirst(srcReg);
				}
				scope.append(new CGIAsmMv("mov", "r" + dstReg, "r" + srcReg));
			}
		}
		for(Byte reg : popRegs) scope.append(new CGIAsm("pop", "r" + reg));*/
	}
	
	private byte[] cellsToRegs(CGCells cells) {
		byte[] result = new byte[cells.getSize()];
		for(int i=0; i<result.length; i++) {
			result[i] = (byte)cells.getId(i);
		}
		return result;
	}
	
	public int getRegPos(byte[] regs, int offset, byte reg) {
		for(int i=offset; i<regs.length; i++) {
			if(regs[i]==reg) return i;
		}
		return -1;
	}
	
	public int getCellsPos(CGCells cells, byte reg) {
		for(int pos=0; pos<cells.getSize();pos++) {
			if(cells.getId(pos)==reg) return pos;
		}
		return -1;
	}

	@Override
	public CGIContainer pushAccBE(CGScope scope, int size, boolean strong) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO <= verbose) result.append(new CGIText(";push accum(BE), size:" + size + (strong ? "[strong]" : "")));

		/* Вообще чушь. Пример генерации когда размер аккумулятора 4Б, а size 2Б
			push c0x00
			push c0x00
			push r19
			push r18
			push r17
			push r16

		for(int i=size; i>acc.getBytes(); i--) {
			result.append(new CGIAsm("push", "c0x00"));
		}
		
		byte[] regs = Utils.getAccRegs(acc.getBytes());
		for(int i=regs.length-1; i>=0; i--) {
			result.append(new CGIAsm("push", "r" + regs[i]));
		}*/
		
		byte[] regs = Utils.getAccRegs(size);
		for(int i=(regs.length-1); i>=0; i--) {
			if(!strong && i>(acc.getBytes()-0x01)) {
				result.append(new CGIAsm("push", "C0x00"));
			}
			else {
				result.append(new CGIAsm("push", "r" + regs[i]));
			}
		}

		if(null!=scope) scope.append(result);
		return result;
	}

	@Override
	public CGIContainer pushAccLE(CGScope scope, int size) throws CompileException {
		CGIContainer result = new CGIContainer();
		if(VERBOSE_LO <= verbose) result.append(new CGIText(";push accum(LE), size:" + size));
		byte[] regs = Utils.getAccRegs(size);
		for(int i=0; i<regs.length; i++) {
			if(i>(acc.getBytes()-0x01)) {
				result.append(new CGIAsm("push", "C0x00"));
			}
			else {
				result.append(new CGIAsm("push", "r" + regs[i]));
			}
		}
		if(null != scope) scope.append(result);
		return result;
	}

	@Override
	public void popAccBE(CGScope scope, int size) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";pop accum(BE)"));
		byte[] regs = Utils.getAccRegs(size);
		for(int i=0; i<regs.length; i++) scope.append(new CGIAsm("pop", "r" + regs[i]));
	}

	//TODO актуализировать
	@Override
	public void eUnary(CGScope scope, Operator op, CGCells cells, boolean toAccum, boolean isFixed, VarType castType, CGExcs excs) throws CompileException {
		//3 блока: 1 считывает значение, 2 выполняет опреацию, 3 записывает значение
		//для регистров все просто, для аккумулятора не доступны POST* и PRE*
		//POST и PRE влияют на аккумулятор, возвращая перед операцией значение или после операции.

		int castBitsSize = (null==castType ? 4 : castType.isReferenceType() ? refSize : castType.getSize())*8;

		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";eUnary " + op + " cells " + cells + (toAccum ? "->" + acc + "/" + castBitsSize : "")));

		if(	CGCells.Type.REG!=cells.getType() && CGCells.Type.ARGS!=cells.getType() && CGCells.Type.STACK_FRAME!=cells.getType() &&
			CGCells.Type.HEAP!=cells.getType() && CGCells.Type.ARRAY!=cells.getType() && CGCells.Type.STAT!=cells.getType() &&
			CGCells.Type.ACC!=cells.getType()) {
			
			throw new CompileException("Unsupported cell type:" + cells.getType());
		}

		byte tmpReg=19;
		if(0x04==acc.getBytes() && CGCells.Type.REG!=cells.getType()) {
			tmpReg = (CGCells.Type.HEAP == cells.getType() ? (byte)28 : (byte)30);
			scope.append(new CGIAsm("push", "r" + tmpReg));
		}
		
		int size = cells.getSize();
		if(size>(castBitsSize/8)) {
			size = castBitsSize/8;
		}
		if(toAccum && acc.getBytes()<size) {
			acc.setBytes(size); // Устанавливаем размер (не требует расширения так как точно будут записано значение данного размера)
		}
		
		byte[] accRegs = Utils.getAccRegs(size);
		if(Operator.PRE_INC == op || Operator.PRE_DEC == op || Operator.POST_INC == op || Operator.POST_DEC == op) {
/*	инкремент не должен расширять тип переменной
			if(toAccum && (Operator.PRE_INC == op || Operator.POST_INC == op)) {
				if(!acc.getFixed()) {
					int requiredBits = acc.getBits()+1;
					acc.setBits(requiredBits>castBitsSize ? castBitsSize : requiredBits); // Еще раз записываем, и если размер изменился
					scope.append(Utils.accResize(acc, verbose)); // То бует выполнено расширение
				}
			}*/

			switch(cells.getType()) {
				case ACC:
					break;
				case ARRAY:
					for(int i=0; i<size; i++) {
						scope.append(new CGIAsmLd("ld", "r" + tmpReg, "x"));
						if(toAccum && (Operator.POST_INC == op || Operator.POST_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						if(0==i) scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "add" : "sub"), "r" + tmpReg + ",C0x01"));
						else scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "adc" : "sbc"), "r" + tmpReg + ",C0x00"));
						codeExcsChecker.mathOverflow(this, scope, excs, null, false, false);
						if(toAccum && (Operator.PRE_INC == op || Operator.PRE_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						scope.append(new CGIAsm("st", "x+,r" + tmpReg));
					}
					break;
				case STAT:
					for(int i=0; i<size; i++) {
						scope.append(new CGIAsmLd("lds", "r" + tmpReg, "_OS_STAT_POOL+" + cells.getId(i)));
						if(toAccum && (Operator.POST_INC == op || Operator.POST_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						if(0==i) scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "add" : "sub"), "r" + tmpReg + ",C0x01"));
						else scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "adc" : "sbc"), "r" + tmpReg + ",C0x00"));
						codeExcsChecker.mathOverflow(this, scope, excs, null, false, false);
						if(toAccum && (Operator.PRE_INC == op || Operator.PRE_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						scope.append(new CGIAsm("sts", "_OS_STAT_POOL+" + cells.getId(i) + ",r" + tmpReg));
					}
					break;
				case REG:
					if(toAccum && (Operator.POST_INC == op || Operator.POST_DEC == op)) {
						for(int i=0; i<size; i++) scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + cells.getId(i)));
					}
					scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "add" : "sub"), "r" + cells.getId(0) + ",C0x01"));
					for(int i=1; i<size; i++) {
						scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "adc" : "sbc"), "r" + cells.getId(i) + ",C0x00"));
					}
					codeExcsChecker.mathOverflow(this, scope, excs, null, false, false);
					if(toAccum && (Operator.PRE_INC == op || Operator.PRE_DEC == op)) {
						for(int i=0; i<size; i++) scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + cells.getId(i)));
					}
					break;
				case ARGS:
				case STACK_FRAME:
					for(int i=0; i<size; i++) {
						scope.append(new CGIAsmIReg('y', true, "r" + tmpReg, cells.getId(i), getCurBlockScope(scope),
													(CGBlockScope)cells.getObject(), CGCells.Type.ARGS == cells.getType()));
						if(toAccum && (Operator.POST_INC == op || Operator.POST_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						if(0==i) scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "add" : "sub"), "r" + tmpReg + ",C0x01"));
						else scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "adc" : "sbc"), "r" + tmpReg + ",C0x00"));
						codeExcsChecker.mathOverflow(this, scope, excs, null, false, false);
						if(toAccum && (Operator.PRE_INC == op || Operator.PRE_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						scope.append(new CGIAsmIReg('y', false, "r" + tmpReg, cells.getId(i), getCurBlockScope(scope), (CGBlockScope)cells.getObject(),
													CGCells.Type.ARGS == cells.getType()));
					}
					break;
				case HEAP:
					for(int i=0; i<size; i++) {
						scope.append(new CGIAsmIReg('z', true, "r" + tmpReg, cells.getId(i)));
						if(toAccum && (Operator.POST_INC == op || Operator.POST_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + tmpReg));
						}
						if(0==i) scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "add" : "sub"), "r" + tmpReg + ",C0x01"));
						else scope.append(new CGIAsm((Operator.PRE_INC==op || Operator.POST_INC==op ? "adc" : "sbc"), "r" + tmpReg + ",C0x00"));
						codeExcsChecker.mathOverflow(this, scope, excs, null, false, false);
						if(toAccum && (Operator.PRE_INC == op || Operator.PRE_DEC == op)) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r"+tmpReg));
						}
						scope.append(new CGIAsmIReg('z', false, "r"+tmpReg, cells.getId(i)));
					}
					break;
			}
		}
		else if(Operator.NOT==op || Operator.BIT_NOT==op || Operator.MINUS==op) {
			switch(cells.getType()) {
				case ARRAY:
					for(int i=0; i<size; i++) {
						if(toAccum) {
							scope.append(new CGIAsmLd("ld", "r" + accRegs[i], "x+"));
							scope.append(new CGIAsm("com", "r" + accRegs[i]));
						}
						else {
							//TODO првести к единому виду tmpReg
							scope.append(new CGIAsmLd("ld", "r"+tmpReg, "x"));
							scope.append(new CGIAsm("com", "r"+tmpReg));
							scope.append(new CGIAsm("st", "x+,r"+tmpReg));
						}
					}
					break;
				case STAT:
					for(int i=0; i<size; i++) {
						if(toAccum) {
							scope.append(new CGIAsmLd("lds", "r" + tmpReg, "_OS_STAT_POOL+" + cells.getId(i)));
							scope.append(new CGIAsm("com", "r" + accRegs[i]));
						}
						else {
							scope.append(new CGIAsmLd("lds", "r" + tmpReg, "_OS_STAT_POOL+" + cells.getId(i)));
							scope.append(new CGIAsm("com", "r"+tmpReg));
							scope.append(new CGIAsm("sts", "_OS_STAT_POOL+" + cells.getId(i) + ",r" + tmpReg));
						}
					}
					break;
				case REG:
					for(int i=0; i<size; i++) {
						if(toAccum) {
							scope.append(new CGIAsmMv("mov", "r" + accRegs[i], "r" + cells.getId(i)));
							scope.append(new CGIAsm("com", "r" + accRegs[i]));
						}
						else {
							scope.append(new CGIAsm("com", "r" + cells.getId(i)));
						}
					}
					break;
				case ARGS:
				case STACK_FRAME:
					for(int i=0; i<size; i++) {
						if(toAccum) {
							scope.append(new CGIAsmIReg('y', true, "r" + accRegs[i], cells.getId(i), getCurBlockScope(scope),
														(CGBlockScope)cells.getObject(), CGCells.Type.ARGS == cells.getType()));
							scope.append(new CGIAsm("com", "r" + accRegs[i]));
						}
						else {
							scope.append(new CGIAsmIReg('y', true, "r" + tmpReg, cells.getId(i), getCurBlockScope(scope),
														(CGBlockScope)cells.getObject(), CGCells.Type.ARGS == cells.getType()));
							scope.append(new CGIAsm("com", "r"+tmpReg));
							scope.append(new CGIAsmIReg('y', false, "r" + tmpReg, cells.getId(i), getCurBlockScope(scope),
														(CGBlockScope)cells.getObject(), CGCells.Type.ARGS == cells.getType()));
						}
					}
					break;
				case HEAP:
					for(int i=0; i<size; i++) {
						if(toAccum) {
							scope.append(new CGIAsmIReg('z', true, "r" + accRegs[i], cells.getId(i)));
							scope.append(new CGIAsm("com", "r" + accRegs[i]));
						}
						else {
							scope.append(new CGIAsmIReg('z', true, "r" + tmpReg, cells.getId(i)));
							scope.append(new CGIAsm("com", "r"+tmpReg));
							scope.append(new CGIAsmIReg('z', false, "r" + tmpReg, cells.getId(i)));
						}
					}
					break;
			}
		}
		if(Operator.MINUS==op) {
			scope.append(new CGIAsm("add", "r" + accRegs[0] + ",C0x01"));
			for(int i=1; i<size; i++) scope.append(new CGIAsm("adc", "r" + accRegs[i] + ",C0x00"));
		}
		if(isFixed) {
			acc.setFixed();
		}
		if(19!=tmpReg) scope.append(new CGIAsm("pop", "r" + tmpReg));
	}
		
	@Override
	public void cellsAction(CGScope scope, CGCells leftCells, VarType leftType, Operator op, CGCells rightCells, VarType rightType,
							VarType castType, CGExcs excs) throws CompileException {
		
		if(Operator.BIT_AND==op || Operator.BIT_OR==op || Operator.BIT_XOR==op) {
			Binary.exec(scope, leftCells, leftType, op, rightCells, rightType, castType, excs, refSize, acc, rtosFeatures, verbose);
		}
		else {
			Arithmetic.exec(this, scope, leftCells, leftType, op, rightCells, rightType, castType, codeExcsChecker, excs, refSize, acc, rtosFeatures, verbose);
		}
	}

	@Override
	public void cellsCpCells(	CGScope scope, CGCells leftCells, VarType leftType, CGCells rightCells, VarType rightType,
								Operator op, boolean isNot, boolean isOr, CGBranch branchScope) throws CompileException {
		CGIContainer cont = new CGIContainer();
				
		String info =	leftCells + "[" + leftType + "] " + op + " " + rightCells + "[" + rightType + "]" +
						" (isOr:" + isOr + ", isNot:" + isNot + ", branch:" + (null==branchScope ? "null" : branchScope.getEnd()) + ")";
		if(VERBOSE_LO <= verbose) cont.append(new CGIText(";cells cp " + info));

		if(isNot) { // Инвертируем выражение заменя AND<->OR и инвертируем операторы сравнения
			isOr = !isOr;
			switch(op) {
				case LT: op = Operator.GTE; break;
				case LTE: op = Operator.GT; break;
				case GT: op = Operator.LTE; break;
				case GTE: op = Operator.LT; break;
				case EQ: op = Operator.NEQ; break;
				case NEQ: op = Operator.EQ; break;
				default: throw new CompileException("CG:constAction: unsupported operator: " + op);
			}
		}
		
		int leftSize = null==leftType ? leftCells.getSize() : (-1==leftType.getSize() ? refSize : leftType.getSize());
		int rightSize = null==rightType ? rightCells.getSize() : (-1==rightType.getSize() ? refSize : rightType.getSize());
		int size = Math.max(leftSize, rightSize);
		
		// Для сравнения не имеет значения какие ограничения установлены аккумулятору - приводим к общему размеру
		if(CGCells.Type.ACC==leftCells.getType() && acc.getBytes()<size) {
			Utils.accGrow(cont, acc, acc.getBytes(), size);
			cont.append(Utils.accResize(acc, verbose));
		}
		
		if(CGCells.Type.STACK==leftCells.getType() && CGCells.Type.STACK==rightCells.getType()) {
			throw new CompileException("cellCpcells " + info + " unsupported both operands in stack");
		}

		if(CGCells.Type.LABEL==leftCells.getType() || CGCells.Type.LABEL==rightCells.getType()) {
			throw new CompileException("cellCpcells " + info + " unsupported label cell type");
		}

		if(CGCells.Type.CONST==leftCells.getType()) {
			// Переносим константу вправо
			CGCells cells = rightCells;
			VarType type = rightType;
			rightCells = leftCells;
			rightType = leftType;
			leftCells = cells;
			leftType = type;
			
			switch(op) {
				case LT: op = Operator.GT; break;
				case LTE: op = Operator.GTE; break;
				case GT: op = Operator.LT; break;
				case GTE: op = Operator.LTE; break;
			}
		}

		if(leftType.isFixedPoint() && (null==rightType || !rightType.isFixedPoint()) && CGCells.Type.CONST==rightCells.getType()) {
			rightType=VarType.FIXED;
			rightCells.setConst(rightCells.getConst() * 256);
		}
		
		Set<String> pushRegs = new HashSet<>();
		String leftReg = "";
		if(0x03>=acc.getBytes()) leftReg = "r19";
		else if(0x02>=acc.getBytes()) leftReg = "r18";
		
		boolean leftIsFixed = (null==leftType ? false : leftType.isFixedPoint());
		boolean rightIsFixed = (null==rightType ? false : rightType.isFixedPoint());
		
		for(int index=0; index<size; index++) {
			switch(leftCells.getType()) { //src
				case ACC:
					if(!leftIsFixed && rightIsFixed) {
						leftReg = (0==index ? "C0x00" : "r"+accRegs[index-1]);
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						leftReg = (index<accRegs.length ? "r" + accRegs[index] : "C0x00");
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				case ARGS:
				case STACK_FRAME:
					if(index>=leftSize) {
						leftReg = "C0x00";
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						if(!leftIsFixed && rightIsFixed) {
							if(0==index) {
								leftReg = "C0x00";
							}
							else {
								if(leftReg.isEmpty()) leftReg = "zl";
								cont.append(new CGIAsmIReg( 'y', true, leftReg, leftCells.getId(index-1), getCurBlockScope(scope),
															(CGBlockScope)leftCells.getObject(), CGCells.Type.ARGS==leftCells.getType()));
							}
							if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
								throw new CompileException("cellCpcells " + info + " unsupported yet");
							}
						}
						else {
							if(leftReg.isEmpty()) leftReg = "zl";
							cont.append(new CGIAsmIReg( 'y', true, leftReg, leftCells.getId(index), getCurBlockScope(scope),
														(CGBlockScope)leftCells.getObject(), CGCells.Type.ARGS==leftCells.getType()));
							if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
								throw new CompileException("cellCpcells " + info + " unsupported yet");
							}
						}
					}
					break;
				case ARRAY:
					if(!leftIsFixed && rightIsFixed) {
						if(0==index) {
							leftReg = "C0x00";
						}
						else {
							if(leftReg.isEmpty()) leftReg = "zl";
							cont.append(new CGIRAsm("ld", leftReg, "x+"));
						}
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						if(leftReg.isEmpty()) leftReg = "zl";
						cont.append(new CGIRAsm("ld", leftReg, "x+"));
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				case HEAP:
					if(!leftIsFixed && rightIsFixed) {
						if(0==index) {
							leftReg = "C0x00";
						}
						else {
							if(leftReg.isEmpty()) leftReg = "yl";
							cont.append(new CGIAsmIReg('z', true, leftReg, leftCells.getId(index-1)));
						}
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}	
					}
					else {
						if(leftReg.isEmpty()) leftReg = "yl";
						cont.append(new CGIAsmIReg('z', true, leftReg, leftCells.getId(index)));
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				case HEAP_ALT:
					if(!leftIsFixed && rightIsFixed) {
						if(0==index) {
							leftReg = "C0x00";
						}
						else {
							if(1==index) {
								scope.append(new CGIAsm("subi", "r26,low(-" + (leftCells.getId(0)) + ")"));
								scope.append(new CGIAsm("sbci", "r27,high(-" + (leftCells.getId(1)) + ")"));
							}
							cont.append(new CGIRAsm("ld", leftReg, "x+"));
						}
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						if(leftReg.isEmpty()) leftReg = "zl";
						if(0==index) {
							scope.append(new CGIAsm("subi", "r26,low(-" + (leftCells.getId(0)) + ")"));
							scope.append(new CGIAsm("sbci", "r27,high(-" + (leftCells.getId(1)) + ")"));
						}
						cont.append(new CGIRAsm("ld", leftReg, "x+"));
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				case REG:
					if(!leftIsFixed && rightIsFixed) {
						leftReg = (0==index ? "C0x00" : "r"+leftCells.getId(index-1));
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						leftReg = (index<leftCells.getSize() ? "r"+leftCells.getId(index) : "C0x00");
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				case STACK:
					if(!leftIsFixed && rightIsFixed) {
						if(0==index) {
							leftReg = "C0x00";
						}
						else {
							if(leftReg.isEmpty()) leftReg = "j8b_atom";
							cont.append(new CGIRAsm("pop", leftReg));
						}
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						if(leftReg.isEmpty()) leftReg = "j8b_atom";
						cont.append(new CGIRAsm("pop", leftReg));
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				case STAT:
					if(!leftIsFixed && rightIsFixed) {
						if(0==index) {
							leftReg = "C0x00";
						}
						else {
							if(leftReg.isEmpty()) leftReg = "zl";
							cont.append(new CGIRAsm("lds", leftReg, "_OS_STAT_POOL+" + rightCells.getId(index-1)));
						}
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, true, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					else {
						if(leftReg.isEmpty()) leftReg = "zl";
						cont.append(new CGIRAsm("lds", leftReg, "_OS_STAT_POOL+" + rightCells.getId(index)));
						if(!cellsCpCellsCommon(scope, cont, leftReg, index, rightCells, size, pushRegs, leftIsFixed, rightIsFixed)) {
							throw new CompileException("cellCpcells " + info + " unsupported yet");
						}
					}
					break;
				default:
					throw new CompileException("cellCpcells " + info + " unsupported yet");
			}
		}
		
		if(leftReg.equals("yl") || leftReg.equals("zl") || leftReg.equals("j8b_atom")) {
			pushRegs.add(leftReg);
		}
		if(pushRegs.contains("j8b_atom") && rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) {
			cont.prepend(new CGIAsm("set"));
			cont.append(new CGIAsm("clt"));
		}
		
		// Сохраняю вначале и восстанавливаю перед условным переходом использованные регистры
		List<String> tmp = new ArrayList<>(pushRegs);
		Collections.sort(tmp);
		for(String reg : tmp) {
			cont.prepend(new CGIRAsm("push" , reg));
			cont.append(new CGIRAsm("pop" , reg));
		}

		CGLabelScope lbSkipInstrScope = new CGLabelScope(null, null, LabelNames.SKIP, false);
		
		// Выполняются все сравнения (в том числе и с fixed)
		// далее реализация условных переходов с учетом знаковых операндов (fixed)
		// TODO основной код сравнений готов, но требует тщательной проверки
		switch(op) {
			case LT:
				if(rightIsFixed) {
					cont.append(new CGIAsmCondJump(isOr ? "brlt" : "brge", branchScope.getEnd()));
				}
				else {
					cont.append(new CGIAsmCondJump(isOr ? "brcs" : "brcc", branchScope.getEnd()));
				}
				break;
			case GTE:
				if(rightIsFixed) {
					cont.append(new CGIAsmCondJump(isOr ? "brge" : "brlt", branchScope.getEnd())); // Если >=
				}
				else {
					cont.append(new CGIAsmCondJump(isOr ? "brcc" : "brcs", branchScope.getEnd())); // Если >=
				}
				break;
			case GT:
				if(rightIsFixed) {
					if(isOr) { // В связке с OR
						cont.append(new CGIAsmCondJump("breq", lbSkipInstrScope));
						cont.append(new CGIAsmCondJump("brge", branchScope.getEnd()));
						lbSkipInstrScope.setUsed();
						cont.append(lbSkipInstrScope);
					}
					else { // В связке с AND 
						cont.append(new CGIAsmCondJump("brlt", branchScope.getEnd()));
						cont.append(new CGIAsmCondJump("breq", branchScope.getEnd()));
					}
				}
				else {
					if(isOr) { // В связке с OR
						cont.append(new CGIAsmCondJump("breq", lbSkipInstrScope)); // Если =, пропустить brcc
						cont.append(new CGIAsmCondJump("brcc", branchScope.getEnd())); // Если >
						lbSkipInstrScope.setUsed();
						cont.append(lbSkipInstrScope);
					}
					else { // В связке с AND 
						cont.append(new CGIAsmCondJump("brcs", branchScope.getEnd())); // Если <
						cont.append(new CGIAsmCondJump("breq", branchScope.getEnd())); // Если =
					}
				}
				break;
			case LTE:
				if(rightIsFixed) {
					if(isOr) {
						cont.append(new CGIAsmCondJump("brlt", branchScope.getEnd()));
						cont.append(new CGIAsmCondJump("breq", branchScope.getEnd()));
					}
					else {
						cont.append(new CGIAsmCondJump("breq", lbSkipInstrScope));
						cont.append(new CGIAsmCondJump("brge", branchScope.getEnd()));
						lbSkipInstrScope.setUsed();
						cont.append(lbSkipInstrScope);
					}
				}
				else {
					if(isOr) {
						cont.append(new CGIAsmCondJump("brcs", branchScope.getEnd())); // Если <
						cont.append(new CGIAsmCondJump("breq", branchScope.getEnd())); // Если =
					}
					else {
						cont.append(new CGIAsmCondJump("breq", lbSkipInstrScope)); // Если =, пропустить brcc
						cont.append(new CGIAsmCondJump("brcc", branchScope.getEnd())); // Если >
						lbSkipInstrScope.setUsed();
						cont.append(lbSkipInstrScope);
					}
				}
				break;
			case NEQ:
				cont.append(new CGIAsmCondJump(isOr ? "brne" : "breq", branchScope.getEnd()));
				break;
			case EQ:
				cont.append(new CGIAsmCondJump(isOr ? "breq" : "brne", branchScope.getEnd()));
				break;
			default:
				throw new CompileException("CG:constAction: unsupported operator: " + op);
		}
		scope.append(cont);
	}

	/**
	 * cellsCpCellsCommon Загружаем правый операнд в регистр и выполняем инструкци сравнения (cp+cpc)
	 * @param scope - область видимости
	 * @param cont - контейнер для генерации кода
	 * @param leftReg - аодготовленный регистр левого операнда
	 * @param index - индекс ячейки
	 * @param rightCells - ячейки правого операнда
	 * @param size - количество ячеек
	 * @param pushRegs - коллекция регистров нуждающихся в сохранении (push/pop)
	 * @param leftIsFixed - признак типа fixed в левом операнде
	 * @param rightIsFixed - признак типа fixed в правом операнде
	 * @return признак успешного выполнения (true)
	 * @throws ru.vm5277.common.exceptions.CompileException 
	 */

	private boolean cellsCpCellsCommon(	CGScope scope, CGIContainer cont, String leftReg, int index, CGCells rightCells, int size, Set<String> pushRegs,
										boolean leftIsFixed, boolean rightIsFixed) throws CompileException {
		String rightReg = "";
		if(!leftReg.equals("r19") && 0x03>=acc.getBytes()) rightReg = "r19";
		else if(!leftReg.equals("r18") && 0x02>=acc.getBytes()) rightReg = "r18";
		
		byte[] accRegs = Utils.getAccRegs(acc.getBytes());
		switch(rightCells.getType()) {
			case ACC:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						rightReg = (index<accRegs.length ? "r"+accRegs[index-1] : "C0x00");
					}
				}
				else {
					rightReg = (index<accRegs.length ? "r"+accRegs[index] : "C0x00");
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case ARGS:
			case STACK_FRAME:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						if(rightReg.isEmpty()) rightReg = "zh";
						cont.append(new CGIAsmIReg( 'y', true, rightReg, rightCells.getId(index-1), getCurBlockScope(scope),
													(CGBlockScope)rightCells.getObject(), CGCells.Type.ARGS == rightCells.getType()));
					}
				}
				else {
					if(index<rightCells.getSize()) {
						if(rightReg.isEmpty()) rightReg = "zh";
						cont.append(new CGIAsmIReg( 'y', true, rightReg, rightCells.getId(index), getCurBlockScope(scope),
													(CGBlockScope)rightCells.getObject(), CGCells.Type.ARGS == rightCells.getType()));
					}
					else {
						rightReg = "C0x00";
					}
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case ARRAY:
				if(leftIsFixed && !rightIsFixed && 0==index) {
					rightReg = "C0x00";
				}
				else {
					if(rightReg.isEmpty()) rightReg = "zh";
					cont.append(new CGIRAsm("ld", rightReg, "x+"));
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case CONST:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						if((index-1)>=rightCells.getSize()) rightReg = "C0x00";
						else if(0x00==rightCells.getId(index-1)) rightReg = "C0x00";
						else if(0x01==rightCells.getId(index-1)) rightReg = "C0x01";
						else if(0x02==rightCells.getId(index-1)) rightReg = "C0x02";
						else if(0xff==rightCells.getId(index-1)) rightReg = "C0xff";
						else {
							if(rightReg.isEmpty()) rightReg = "zh";
							cont.append(new CGIAsmLd("ldi", rightReg, Integer.toString(rightCells.getId(index-1))));
						}
					}
					cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				}
				else {
					if(0==index) {
						cont.append(new CGIRAsm("cpi", leftReg, Integer.toString(rightCells.getId(index))));
					}
					else {
						if(index>=rightCells.getSize()) rightReg = "C0x00";
						else if(0x00==rightCells.getId(index)) rightReg = "C0x00";
						else if(0x01==rightCells.getId(index)) rightReg = "C0x01";
						else if(0x02==rightCells.getId(index)) rightReg = "C0x02";
						else if(0xff==rightCells.getId(index)) rightReg = "C0xff";
						else {
							if(rightReg.isEmpty()) rightReg = "zh";
							cont.append(new CGIAsmLd("ldi", rightReg, Integer.toString(rightCells.getId(index))));
						}
						cont.append(new CGIRAsm("cpc", leftReg, rightReg));
					}
				}
				break;
			case HEAP:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						if(rightReg.isEmpty()) rightReg = "yh";
						cont.append(new CGIAsmIReg('z', true, rightReg, rightCells.getId(index-1)));
					}
				}
				else {
					if(index<rightCells.getSize()) {
						if(rightReg.isEmpty()) rightReg = "yh";
						cont.append(new CGIAsmIReg('z', true, rightReg, rightCells.getId(index)));
					}
					else {
						rightReg = "C0x00";
					}
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case HEAP_ALT:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						if(rightReg.isEmpty()) rightReg = "zh";
						if(1==index) {
							scope.append(new CGIAsm("subi", "r26,low(-" + (rightCells.getId(0)) + ")"));
							scope.append(new CGIAsm("sbci", "r27,high(-" + (rightCells.getId(1)) + ")"));
						}
						cont.append(new CGIRAsm("ld", rightReg, "x+"));
					}
				}
				else {
					if(rightReg.isEmpty()) rightReg = "zh";
					if(0==index) {
						scope.append(new CGIAsm("subi", "r26,low(-" + (rightCells.getId(0)) + ")"));
						scope.append(new CGIAsm("sbci", "r27,high(-" + (rightCells.getId(1)) + ")"));
					}
					cont.append(new CGIRAsm("ld", rightReg, "x+"));
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case REG:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						rightReg = (index<rightCells.getSize() ? "r"+rightCells.getId(index-1) : "C0x00");
					}
				}
				else {
					rightReg = (index<rightCells.getSize() ? "r"+rightCells.getId(index) : "C0x00");
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case STACK:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						if(rightReg.isEmpty()) rightReg = "j8b_atom";
						cont.append(new CGIRAsm("pop", rightReg));
					}
				}
				else {
					if(index<rightCells.getSize()) {
						if(rightReg.isEmpty()) rightReg = "j8b_atom";
						cont.append(new CGIRAsm("pop", rightReg));
					}
					else {
						rightReg = "C0x00";
					}
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			case STAT:
				if(leftIsFixed && !rightIsFixed) {
					if(0==index) {
						rightReg = "C0x00";
					}
					else {
						if(rightReg.isEmpty()) rightReg = "zh";
						cont.append(new CGIRAsm("lds", rightReg, "_OS_STAT_POOL+" + rightCells.getId(index-1)));
					}
				}
				else {
					if(index<rightCells.getSize()) {
						if(rightReg.isEmpty()) rightReg = "zh";
						cont.append(new CGIRAsm("lds", rightReg, "_OS_STAT_POOL+" + rightCells.getId(index)));
					}
					else {
						rightReg = "C0x00";
					}
				}
				cont.append(new CGIRAsm((0==index ? "cp" : "cpc"), leftReg, rightReg));
				break;
			default:
				return false;
		}
		
		if(rightReg.equals("yh") || rightReg.equals("zh") || rightReg.equals("j8b_atom")) {
			pushRegs.add(rightReg);
		}
		return true;
	}
	
	@Override
	public void boolAccCond(CGScope scope, CGBranch branchScope, boolean byBit0) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";accum bool is true"));
		if(!byBit0) {
			scope.append(new CGIAsm("tst", "r16"));
			scope.append(new CGIAsmCondJump("breq", branchScope.getEnd()));
		}
		else {
			scope.append(new CGIAsmSkipInstr("sbrs", "r16,0x00"));
			scope.append(new CGIAsmJump(JUMP_INSTR, branchScope.getEnd(), false));
		}
	}

	@Override
	public void boolFlagCond(CGScope scope, boolean inverted, CGBranch branchScope) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";flag is set!"));
		scope.append(new CGIAsmCondJump(inverted ? "brcs" : "brcc", branchScope.getEnd()));
	}

	@Override
	public CGIContainer eNewInstance(	CGScope scope, int heapSize, CGLabelScope metaLabel, VarType type, InstanceType instType,  CGIContainer postfixCont,
										CGExcs excs) throws CompileException {
		CGIContainer cont = new CGIContainer();
		
		if(VERBOSE_LO <= verbose) cont.append(new CGIText(";eNewInstance " + instType + (null!=type  ? "[" + type + "]" : "") + ", heap size:" + heapSize));
		
		setFeature(RtosFeature.OS_FT_DRAM);
		
//TODO добавить расширенные заголовки для Thread и TimerTask
/*
;---Структура заголовка класса Thread для refSize=0x02---
;---0x00-2B heap size (low/high) - с учетом multithreading данных
;---0x02-1B link counter
;---0x03-2B metadata addr (low/high)
;---данные-для-multithreading---
;---0x05-1B bits(старший ниббл) and state(младший ниббл)
;---0x06-2B next thread (low/high)
;---0x08-2B stack addr (low/high)
;---0x0a-2B stack size (low/high)
;---0x0c-17B high regs + sreg block
;---0x1c-1B sreg
;---0x1d-2B ret point (low/high)

;---Структура заголовка класса TimerTask для refSize=0x02---
;---0x00-2B heap size (low/high) - с учетом multithreading данных
;---0x02-1B link counter
;---0x03-2B metadata addr (low/high)
;---данные-для-multithreading---
;---0x05-1B bits(старший ниббл) and state(младший ниббл)
;---0x06-2B next thread (low/high)
;---0x08-2B stack addr (low/high)
;---0x0a-2B stack size (low/high)
;---0x0c-17B high regs + sreg block
;---0x1c-1B sreg
;---0x1d-2B ret point (low/high)
;---0x1f-2B timestamp
;---0x22-2B period (x1ms)
*/

		if(InstanceType.FIRST_THREAD==instType) {
			RTOSLibs.NEW_THREAD.setRequired();
			cont.append(new CGIAsmLd("ldi", "r16", ""+getThreadHeaderSize()));
			cont.append(new CGIAsmLd("ldi", "r17", "0x00"));
			cont.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_thread", true));
			codeExcsChecker.outOfMemory(this, cont, excs);
			cont.append(new CGIAsm("std", "z+0x05,C0x02")); // STATEBITS Выполняется
			cont.append(new CGIRAsm("movw", "pid_l", "zl")); // Устанавливаем pid

			// Точка возврата в конце основной нити
			cont.append(new CGIAsmLdLabel("ldi", "r19", "low(_OS_TASK_ENDPOINT)"));
			cont.append(new CGIRAsm("push", "r19"));
			cont.append(new CGIAsmLdLabel("ldi", "r19", "high(_OS_TASK_ENDPOINT)"));
			cont.append(new CGIRAsm("push", "r19"));

		}
		else if(InstanceType.NO_PARENT==instType) {
			RTOSLibs.NEW_CLASS.setRequired();
			cont.append(new CGIAsmLd("ldi", "r16", "low(" + heapSize + ")"));
			cont.append(new CGIAsmLd("ldi", "r17", "high(" + heapSize + ")"));
			cont.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_class", true));
			codeExcsChecker.outOfMemory(this, cont, excs);
			cont.append(new CGIAsm("std", "z+0x02,c0xff")); //refCntr
			cont.append(new CGIAsmLdLabel("ldi", "r19", "low(" + metaLabel.getName() + "*2)"));
			cont.append(new CGIAsm("std", "z+0x03,r19"));
			cont.append(new CGIAsmLdLabel("ldi", "r19", "high(" + metaLabel.getName()+ "*2)"));
			cont.append(new CGIAsm("std", "z+0x04,r19"));
		}
		else if(InstanceType.CLASS==instType || InstanceType.NATIVE_CALLBACK==instType) {
			RTOSLibs.NEW_CLASS.setRequired();
			cont.append(new CGIAsmLd("ldi", "r16", "low(" + heapSize + ")"));
			cont.append(new CGIAsmLd("ldi", "r17", "high(" + heapSize + ")"));
			cont.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_class", true));
			codeExcsChecker.outOfMemory(this, cont, excs);
			cont.append(new CGIAsm("std", "z+0x02,c0x00"));
			cont.append(new CGIAsmLdLabel("ldi", "r19", "low(" + metaLabel.getName() + "*2)"));
			cont.append(new CGIAsm("std", "z+0x03,r19"));
			cont.append(new CGIAsmLdLabel("ldi", "r19", "high(" + metaLabel.getName()+ "*2)"));
			cont.append(new CGIAsm("std", "z+0x04,r19"));
		}
		else if(InstanceType.THREAD==instType) {
			RTOSLibs.NEW_THREAD.setRequired();
			cont.append(new CGIAsmLd("ldi", "r16", "low(" + heapSize + ")"));
			cont.append(new CGIAsmLd("ldi", "r17", "high(" + heapSize + ")"));
			cont.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_thread", true));
			codeExcsChecker.outOfMemory(this, cont, excs);
			cont.append(new CGIAsmLdLabel("ldi", "r19", "low(" + metaLabel.getName() + "*2)"));
			cont.append(new CGIAsm("std", "z+0x03,r19"));
			cont.append(new CGIAsmLdLabel("ldi", "r19", "high(" + metaLabel.getName()+ "*2)"));
			cont.append(new CGIAsm("std", "z+0x04,r19"));
			cont.append(new CGIAsm("std", "z+0x05,C0x00")); // STATEBITS Не готова, ждем инициализации

		}
		else if(InstanceType.TIMER==instType) {
			RTOSLibs.NEW_THREAD.setRequired();
			cont.append(new CGIAsmLd("ldi", "r16", "low(" + heapSize + ")"));
			cont.append(new CGIAsmLd("ldi", "r17", "high(" + heapSize + ")"));
			cont.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_thread", true));
			codeExcsChecker.outOfMemory(this, cont, excs);
			cont.append(new CGIAsmLdLabel("ldi", "r19", "low(" + metaLabel.getName() + "*2)"));
			cont.append(new CGIAsm("std", "z+0x03,r19"));
			cont.append(new CGIAsmLdLabel("ldi", "r19", "high(" + metaLabel.getName()+ "*2)"));
			cont.append(new CGIAsm("std", "z+0x04,r19"));
			cont.append(new CGIAsm("std", "z+0x05,C0x00")); // STATEBITS Не готова, ждем инициализации
			//TODO записать период
		}

		if(null!=postfixCont && (InstanceType.THREAD==instType || InstanceType.TIMER==instType)) {
			postfixCont.append(new CGIAsmLdLabel("ldi", "r19", "0x00")); //TODO костыль. Не менять порядок и не упрощать, см CGCLassScope.getSource
			postfixCont.append(new CGIAsm("std", "z+0x1d,r19"));
			postfixCont.append(new CGIAsmLdLabel("ldi", "r19", "0x00"));
			postfixCont.append(new CGIAsm("std", "z+0x1e,r19"));
			cont.append(postfixCont);
		}

		int headerSize;
		switch(instType) {
			case THREAD:
			case FIRST_THREAD:
				headerSize = getThreadHeaderSize();
				break;
			case TIMER:
				headerSize = getTimerHeaderSize();
				break;
			default:
				headerSize = CLASS_HEADER_SIZE;
		}
		if(InstanceType.FIRST_THREAD!=instType && heapSize>headerSize) {
			int procOffset = headerSize-CLASS_HEADER_SIZE;
			int fieldsSize = heapSize-headerSize;
			// При offset=0 вызов процедуры состоит из 3х инструкций, иначе из 4 или 5 (4 если оптимизатор заменить сложение на ADIW)
			if(((0==procOffset && fieldsSize<=0x03) || (0!=procOffset && fieldsSize<=0x04)) && (heapSize-1)<=MAX_IREG_OFFSET) {
				// Дорого вызывать процедуру, просто размещаем несколько инструкций для инициализации полей
				for(int i=0; i<fieldsSize; i++) {
					cont.append(new CGIRAsm("std", "z+" + ((heapSize-fieldsSize) + i), "C0x00"));
				}
			}
			else {
				RTOSLibs.CLEAR_FIELDS.setRequired();
				cont.append(new CGIAsmLd("ldi", "r16", "low(" + (heapSize-headerSize-1) + ")")); //Размер полей -1 байт (оптимизация функции)
				cont.append(new CGIAsmLd("ldi", "r17", "high(" + (heapSize-headerSize-1) + ")"));
				if(0!=procOffset) {
					//Необходимо сместить Z - пропустить байты расширенного заголовка
					cont.append(new CGIRAsm("add", "zl", "low(" + (headerSize-CLASS_HEADER_SIZE) + ")"));
					cont.append(new CGIRAsm("adc", "zh", "high(" + (headerSize-CLASS_HEADER_SIZE) + ")"));
				}
				cont.append(new CGIAsmCall(CALL_INSTR, "j8bproc_clear_fields_nr", true));
			}
		}

		if(null!=scope) scope.append(cont);
		return cont;
	}
	
	@Override
	public void invokeConstr(CGScope scope, CGLabelScope lScope) throws CompileException {
		call(scope, lScope);
		acc.setSize(VarType.CLASS);
	}
	
	@Override
	public void eNewArray(CGScope scope, VarType type, int depth, int[] cDims, CGExcs excs) throws CompileException {
		setFeature(RtosFeature.OS_FT_DRAM);
		RTOSLibs.NEW_ARRAY.setRequired();
		
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";eNewArray " + type));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
		
		VarType vt = type;
		while(vt.isArray()) {
			vt = vt.getElementType();
		}
		int typeSize = (-1 == vt.getSize() ? getRefSize() : vt.getSize());
		int typeBits = (0x04==typeSize ? 0x02 : typeSize-1);

		//TODO 0x02 - количество байт под размер массива
		// Флаги: 0x07-isView, 0x06-расширенный тип данных(2байта), 0x05,0x04-размер ячейки-1, 0x02-0x00-глубина-1
		int headerSize = 0x01+0x01+0x01+depth*0x02; //TODO учет только 1 байтового размера типов
		if(null!=cDims) { //Размеры массива известны на момент компиляции
			// Флаги и глубина(1 байт) + refCount(1байт) + тип данных(1байт) + размеры(2/4/6 байт) + тело(данные x байт) данных
			//ARR:
			//HEADER:
			//1B flags&depth
			//1B refCount
			//1B type
			//2B size d1 (l/h)
			//0/2B size d2 (l/h)
			//0/2B size d3 (l/h)
			//DATA

			int dataSize = cDims[0] * (0!=cDims[1] ? cDims[1] : 0x01) * (0!=cDims[2] ? cDims[2] : 0x01) * typeSize;

			//TODO добавить проверку переполнения
			scope.append(new CGIAsmLd("ldi", "r16", Long.toString((headerSize+dataSize)&0xff)));
			scope.append(new CGIAsmLd("ldi", "r17", Long.toString(((headerSize+dataSize)>>0x08)&0xff)));
			scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_array", true)); //Возвращает в аккумуляторе(r16,r17) адрес выделенной памяти
			codeExcsChecker.arrOutOfMemory(this, scope, excs, null);
			scope.append(new CGIAsmLd("ldi", "r19", Long.toString((typeBits<<0x04)+(depth-1)))); //TODO учет только 1 байтового размера типов
			scope.append(new CGIAsm("st", "x+,r19")); // Флаги и глубина
			scope.append(new CGIAsm("st", "x+,C0x01")); // Количество ссылок(массив не может быть создан без присваивания)
			scope.append(new CGIAsmLd("ldi", "r19", Long.toString(vt.getId()&0xff))); //TODO учет только 1 байтового размера типов
			scope.append(new CGIAsm("st", "x+,r19"));
			for(int i=0; i<depth; i++) {
				// Размер каждого измерения (BE - старший байт по младшему адресу)
				// Update - меняю на LE для общего стандарта (большая часть функций RTOS ожидает LE)
				scope.append(new CGIAsmLd("ldi", "r19", Long.toString(cDims[i]&0xff)));
				scope.append(new CGIAsm("st", "x+,r19"));
				scope.append(new CGIAsmLd("ldi", "r19", Long.toString((cDims[i]>>0x08)&0xff)));
				scope.append(new CGIAsm("st", "x+,r19"));
			}
			// Дальше идут данные массива
		}
		else {  //Размеры массива не известны на момент компиляции (в стеке лежат размеры - каждый 2 байта)
			byte[] popRegIds = new byte[depth*2];
			for(int i=0; i<popRegIds.length; i++) {
				popRegIds[i] = 19; //Подготавливаю список регистров в стеке, для возврата стека на корректный адрес
			}
			
			scope.append(new CGIAsmLd("lds", "r28", "SPL"));
			if(defSph) scope.append(new CGIAsmLd("lds", "r29", "SPH"));
			scope.append(new CGIAsm("adiw", "r28,0x01"));
			// Вычисляем размер данных
			if(1==depth) {
				scope.append(new CGIAsmLd("ld", "r16", "y+"));
				scope.append(new CGIAsmLd("ld", "r17", "y+"));
			}
			else {
				RTOSLibs.MATH_MUL16.setRequired();
				scope.append(new CGIAsmLd("ldi", "r16", Long.toString(depth)));
				scope.append(new CGIAsmMv("mv", "j8b_atom", "r16"));
				scope.append(new CGIAsmLd("ldi", "r16", "0x01"));
				scope.append(new CGIAsmLd("ldi", "r17", "0x00"));
				CGLabelScope lbScope = new CGLabelScope(null, null, LabelNames.LOOP, true);
				scope.append(lbScope);
				scope.append(new CGIAsmLd("ld", "r19", "y+"));
				scope.append(new CGIAsmLd("ld", "r18", "y+"));
				scope.append(new CGIAsmCall(CALL_INSTR, "os_mul16", true));
				codeExcsChecker.arrMathOverflow(this, scope, excs, popRegIds);
				scope.append(new CGIAsm("dec", "j8b_atom"));
				scope.append(new CGIAsmCondJump("brne" , lbScope));
			}
			// Учитываем размер типа
			if(0x01!=typeSize) {
				scope.append(new CGIAsm("lsl", "r16"));
				scope.append(new CGIAsm("rol", "r17"));
				if(0x04==typeSize) {
					scope.append(new CGIAsm("lsl", "r16"));
					scope.append(new CGIAsm("rol", "r17"));
				}
				codeExcsChecker.arrMathOverflow(this, scope, excs, popRegIds);
			}
			// Учитываем заголовок массива
			scope.append(new CGIAsm("subi", "r16,low(-" + headerSize + ")"));
			scope.append(new CGIAsm("sbci", "r17,high(-" + headerSize + ")"));
			scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_new_array", true));
			codeExcsChecker.arrOutOfMemory(this, scope, excs, popRegIds);
			scope.append(new CGIAsmLd("ldi", "r19", Long.toString((typeBits<<0x04)+depth-1))); //TODO учет только 1 байтового размера типов
			scope.append(new CGIAsm("st", "x+,r19")); // Флаги и глубина
			scope.append(new CGIAsm("st", "x+,C0x01")); // Количество ссылок(массив не может быть создан без присваивания)
			scope.append(new CGIAsmLd("ldi", "r19",  Long.toString(vt.getId()&0xff))); //TODO учет только 1 байтового размера типов
			scope.append(new CGIAsm("st", "x+,r19"));
			for(int i=0; i<depth; i++) {
				// Размер каждого измерения (BE - старший байт по младшему адресу)
				//TODO проверить и переделать на LE
				scope.append(new CGIAsm("pop", "r19"));
				scope.append(new CGIAsm("st", "x+,r19"));
				scope.append(new CGIAsm("pop", "r19"));
				scope.append(new CGIAsm("st", "x+,r19"));
			}
			// Дальше идут данные массива
		}

		acc.setBytes(0x02);
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}

	@Override
	public void eNewArrView(CGScope scope, int depth, CGExcs excs) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";eNewArrView depth: " + depth));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));

		// Флаги: 0x07-isView, 0x06-расширенный тип данных(2байта), 0x05,0x04-размер ячейки-1, 0x02-0x00-глубина-1		
		// Флаги и глубина(1 байт) + адрес массива + размеры(2/4 байта)
		//ARR:
		//HEADER:
		//1B flags&depth
		//2B arr addr
		//2B index 0
		//0/2B index 1

		
		setFeature(RtosFeature.OS_FT_DRAM);
		setFeature(RtosFeature.OS_FT_ARRVIEW);
		RTOSLibs.ARRVIEW_MAKE.setRequired();
		
		scope.append(new CGIRAsm("push", "r24"));
		scope.append(new CGIAsmLd("ldi", "r24", Long.toString(0x80+depth)));
		scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_arrview_make", true)); // Результат в ACCUM
		scope.append(new CGIRAsm("pop", "r24"));
		codeExcsChecker.arrOutOfMemory(this, scope, excs, null);
		acc.setBytes(0x02);
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}

	@Override
	public void invokeInterfaceMethod(CGScope scope, String className, String methodName, VarType type, VarType[] types, VarType ifaceType, int methodSN)																										throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";invokeInterfaceMethod " + type + " " + className + "." + methodName));
		
		RTOSLibs.INVOKE_METHOD.setRequired();
		scope.append(new CGIAsmLd("ldi", "r16", Long.toString(ifaceType.getId())));
		scope.append(new CGIAsmLd("ldi", "r17", Long.toString(methodSN))); // Порядковый номер метода без статических и нативных методов
		scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_invoke_method_nr", true));
//Похоже рудимент, код перенесен в CGBlockScope
/*		int argsSize = 0;
		for(VarType argType : types) {
			argsSize += (-1 == argType.getSize() ? getRefSize() : argType.getSize());
		}
		if(0 != argsSize) scope.append(blockFree(argsSize));
		if(0!=types.length) scope.append(popHeapReg(null, false));*/

		acc.setSize(type);
	}
	
	@Override
	public void methodInvoke(CGScope scope, CGLabelScope lbScope, String signature, VarType type, boolean isStatic) throws CompileException {
		if(VERBOSE_LO <= verbose) {
			scope.append(new CGIText(";invoke" + (isStatic ? "Static " : " ") + signature));
		}

		lbScope.setUsed();
		scope.append(new CGIAsmCall(CALL_INSTR, lbScope.getName(), false));
		if(null!=type) acc.setSize(type);
	}

	// Возвращаем имя функции кодогенератора, если не null, вместо вызова нативной функции
	@Override
	public NativeBinding nativeMethodInit(CGScope scope, String signature) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";Native method " + signature));
		NativeBinding nb = null;
		if(null!=device.getLocalNbMap()) {
			nb = device.getLocalNbMap().get(signature);
		}
		if(null==nb) {
			nb = device.getPlatform().getNativeBinding(signature);
		}
		
		Set<Byte> uniqueSet = new HashSet<>();
		byte[][] regs = null;
		if(null!=nb) {
			regs = nb.getRegs();

			if(null!=regs) {
				StringBuilder sb = new StringBuilder();
				for(int i=0; i<regs.length; i++) {
					sb.append(StrUtils.printHexBinary(regs[i]));
					for(int j=0; j<regs[i].length; j++) {
						if(!uniqueSet.add(regs[i][j])) {
							throw new CompileException("Duplicate register " + regs[i][j] + " in native binding '" + signature + "'");
						}
					}
				}

				scope.append(new CGIMeta("START_METHOD:" + sb.toString() + " " + signature));
			}
			//TODO добавить проверку после ввода виртуальных портов.
		}
		nativeMethodRegs.add(regs);
		return nb;
	}
	
	@Override
	public void nativeMethodSetArg(CGScope scope, String signature, List<Byte> storedRegs, int index, boolean isFixed) throws CompileException {
		if(0!=index || null!=nativeMethodRegs.peek()) {
			if(null==nativeMethodRegs.peek() || index>=nativeMethodRegs.peek().length) {
				throw new CompileException("Invalid number of arguments for '" + signature);
			}

			byte[] regs = nativeMethodRegs.peek()[index];
			if(acc.getBytes()>regs.length) {
				scope.append(new CGIText(";TODO check acc overflow: " + acc + ", expected size:" + regs.length));
			}
			if(isFixed) acc.setFixed();
			else acc.setBytes(regs.length);
			scope.append(Utils.accResize(acc, verbose));

//			Аккумулятор может быть больше, это ни о чем не говорит
//			if(accum.getSize()>regs.length) {
//				throw new CompileException("Accum value too large for argument N" + index + " passing, method: " + signature);
//			}


			// Сохраняем регистры которые перезаписываем для передачи результата
			for(int i=0; i<regs.length; i++) {
				byte dstReg = regs[i];
				//TODO Игнорируем регистровую пару X, так как используется только кратковременно - для работы с ячейкой массива
				if(26==dstReg || 27==dstReg || (acc.getBytes()>i && dstReg==accRegs[i])) continue;

				boolean dstIsUsedAcc = false;
				//int accSize = (accumStack.isEmpty() ? acc.getBytes() : (-1==accumStack.peek().getK().getSize() ? refSize : accumStack.peek().getK().getSize()));
				// Не понятно ограничение, проверяем на все регистры акумулятора
				for(byte accReg : Utils.getAccRegs(0x04)) {//accSize)) {
					if(dstReg==accReg) {
						dstIsUsedAcc = true;
						break;
					}
				}
				if(!dstIsUsedAcc && !storedRegs.contains(dstReg)) {
					//scope.append(new CGIRAsm("push", "r" + dstReg));
					storedRegs.add(dstReg);
				}
			}

			//TODO не учитываем что регистр может уже использоваться!
			byte[] accRegs = Utils.getAccRegs(acc.getBytes());
			for(int i=0; i<regs.length; i++) {
				byte dstReg = regs[i];
				if(acc.getBytes()>i) {
					if(dstReg==accRegs[i]) continue;
					scope.append(new CGIAsmMv("mov", "r" + dstReg, "r" + accRegs[i]));
				}
				else {
					scope.append(new CGIAsmLd("ldi", "r" + dstReg, "0"));
				}
			}
		}
	}

	@Override
	public void nativeMethodInvoke(CGScope scope, NativeBinding nb, String signature, List<Byte> storedRegs, VarType type, boolean sendThis)
																																	throws CompileException {
		if(VERBOSE_LO <= verbose) {
			scope.append(new CGIText(";invokeNative " + signature));
		}

		nativeMethodRegs.pop();
		
		if(sendThis) {
			byte[] regs = nb.getRegs()[0x00];
			if(0x02!=regs.length) throw new CompileException("Invalid THIS native binding registers for" + signature);
			byte reg = regs[0];
			if(!isAccumReg(reg)) {
				scope.append(new CGIRAsm("push", "r"+reg));
			}
			reg = regs[1];
			if(!isAccumReg(reg)) {
				scope.append(new CGIRAsm("push", "r"+reg));
			}

			scope.append(new CGIAsmMv("mov", "r"+regs[0], "r"+heapRegs[0]));
			scope.append(new CGIAsmMv("mov", "r"+regs[1], "r"+heapRegs[1]));
		}
		
		// signature может быть null, если вызываемого метода не существует, а задача метода сводится только к подготовке данных в конкретные регистры
		if(null!=signature) {
			scope.append(new CGIAsmCall(CALL_INSTR, nb.getRTOSFunction(), true));
		}

		if(sendThis) {
			byte[] regs = nb.getRegs()[0x00];
			byte reg = regs[1];
			if(!isAccumReg(reg)) {
				scope.append(new CGIRAsm("pop", "r"+reg));
			}
			reg = regs[0];
			if(!isAccumReg(reg)) {
				scope.append(new CGIRAsm("pop", "r"+reg));
			}
		}

		for(int i=storedRegs.size()-1; i>=0; i--) {
			scope.append(new CGIRAsm("pop", "r"+storedRegs.get(i)));
		}

		acc.setSize(type);
		scope.append(new CGIMeta("END_METHOD " + signature));
	}
	
	@Override
	public boolean functApply(CGScope scope, String funct, long[] constants) throws CompileException {
		 //Не все Мк могут переключать состояние пина инструкцией SBI PINx
		if(funct.equalsIgnoreCase("pin_invert") && 0==device.getDefNum("SBI_TOGGLE_SUPPORT")) return false;

		if(VERBOSE_LO <= verbose) {
			scope.append(new CGIText(";functApply " + funct + ", const:" + StrUtils.toString(constants)));
		}
		nativeMethodRegs.pop();

		//TODO для множественных иснтрукций не забывать про:
		//if(RTOSFeatures.contains(RTOSFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
		//if(RTOSFeatures.contains(RTOSFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
		
		switch(funct) {
			case "pin_hi":
				if(0x01!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				String param = "PORT" + (char)('A'+(constants[0x00]>>0x04));
				scope.append(new CGIAsm("sbi", param + ", " + (constants[0x00]&0x0f)));
				break;
			case "pin_lo":
				if(0x01!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "PORT" + (char)('A'+(constants[0x00]>>0x04));
				scope.append(new CGIAsm("cbi", param + ", " + (constants[0x00]&0x0f)));
				break;
			case "pin_set":
				if(0x02!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "PORT" + (char)('A'+(constants[0x00]>>0x04));
				if(0x01==constants[0x01]) {
					scope.append(new CGIAsm("sbi", param + ", " + (constants[0x00]&0x0f)));
				}
				else {
					scope.append(new CGIAsm("cbi", param + ", " + (constants[0x00]&0x0f)));
				}
				break;

			case "pin_invert":
				if(0x01!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "PIN" + (char)('A'+(constants[0x00]>>0x04));
				scope.append(new CGIAsm("sbi", param + ", " + (constants[0x00]&0x0f)));
				break;
			case "port_set_state":
				if(0x02!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "PORT" + (char)('A'+(constants[0x00]));
				if(0x00==constants[0x01]) {
					scope.append(new CGIAsm("out", param + ",C0x00"));
				}
				else if(0x01==constants[0x01]) {
					scope.append(new CGIAsm("out", param + ",C0x01"));
				}
				else if(0x01==constants[0x01]) {
					scope.append(new CGIAsm("out", param + ",C0xFF"));
				}
				else {
					scope.append(new CGIAsmLd("ldi", "r16", Long.toString(constants[0x01])));
					scope.append(new CGIAsm("out", param + ", r16"));
				}
				break;
			case "pin_out":
				if(0x01!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "DDR" + (char)('A'+(constants[0x00]>>0x04));
				scope.append(new CGIAsm("sbi", param + ", " + (constants[0x00]&0x0f)));
				break;
			case "pin_get":
				if(0x01!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "PIN" + (char)('A'+(constants[0x00]>>0x04));
				scope.append(new CGIAsm("sec"));
				scope.append(new CGIAsm("sbis", param + ", " + (constants[0x00]&0x0f)));
				scope.append(new CGIAsm("clc"));
				break;
			case "pin_in":
				if(0x01!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "DDR" + (char)('A'+(constants[0x00]>>0x04));
				scope.append(new CGIAsm("cbi", param + ", " + (constants[0x00]&0x0f)));
				break;
			case "port_set_mode":
				if(0x02!=constants.length) throw new CompileException(toString() + " invalid parameters for funct:" + funct);
				param = "DDR" + (char)('A'+(constants[0x00]));
				if(0x00==constants[0x01]) {
					scope.append(new CGIAsm("out", param + ",C0x00"));
				}
				else if(0x01==constants[0x01]) {
					scope.append(new CGIAsm("out", param + ",C0x01"));
				}
				else if(0x01==constants[0x01]) {
					scope.append(new CGIAsm("out", param + ",C0xFF"));
				}
				else {
					scope.append(new CGIAsmLd("ldi", "r16", Long.toString(constants[0x01])));
					scope.append(new CGIAsm("out", param + ", r16"));
				}
				break;
			case "dispatcher_lock":
				if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
				break;
			case "dispatcher_unlock":
				if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
				break;
			case "uptime_b0":
				acc.setBytes(0x01);
				scope.append(new CGIRAsm("lds", "r16" ,"_OS_UPTIME+0x00"));
				break;
			default:
				throw new CompileException(toString() + " unsupported funct:" + funct);
		}
		return true;
	}
	
	@Override
	public void updateClassRefCount(CGScope scope, CGCells cells, boolean isInc) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";class refCount" + (isInc ? "++" : "--") + " for " + cells));
		
		switch(cells.getType()) {
			case REG:
				regsMv(scope, cellsToRegs(cells), Utils.getAccRegs(0x02));
				break;
			case ARGS:
			case STACK_FRAME:
				scope.append(new CGIAsmIReg('y', true, "r"+REG_ACCUM_L, cells.getId(0), getCurBlockScope(scope), (CGBlockScope)cells.getObject(),
											CGCells.Type.ARGS==cells.getType()));
				scope.append(new CGIAsmIReg('y', true, "r"+REG_ACCUM_H, cells.getId(1), getCurBlockScope(scope), (CGBlockScope)cells.getObject(),
											CGCells.Type.ARGS==cells.getType()));
				break;
			case HEAP:
				if(0x02==getRefSize()) {
					scope.append(new CGIAsmIReg('z', true, "r"+REG_ACCUM_L, cells.getId(0)));
					scope.append(new CGIAsmIReg('z', true, "r"+REG_ACCUM_H, cells.getId(1)));
				}
				break;
			case STACK:
				scope.append(new CGIRAsm("pop", "r"+REG_ACCUM_L));
				scope.append(new CGIRAsm("pop", "r"+REG_ACCUM_H));
				break;
			case STAT:
				scope.append(new CGIAsmLd("lds", "r"+REG_ACCUM_L, "_OS_STAT_POOL" + cells.getId(0)));
				scope.append(new CGIAsmLd("lds", "r"+REG_ACCUM_H, "_OS_STAT_POOL" + cells.getId(1)));
				break;
			default:
				throw new CompileException("Unsupported cell type:" + cells.getType());
		}

		RTOSLibs.CLASS_REFCOUNT.setRequired();
		if(isInc) {
			scope.append(new CGIAsmCall(CALL_INSTR, RTOSLibs.CLASS_REFCOUNT_PROCS.J8BPROC_CLASS_REFCOUNT_INC_NR.name().toLowerCase(), true));
		}
		else {
			scope.append(new CGIAsmCall(CALL_INSTR, RTOSLibs.CLASS_REFCOUNT_PROCS.J8BPROC_CLASS_REFCOUNT_DEC_NR.name().toLowerCase(), true));
		}
	}
	
	@Override
	public void updateArrRefCount(CGScope scope, CGCells cells, boolean isInc) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(	";arr refCount" + (isInc ? "++" : "--") + " for " + cells));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));

		if(null != cells) {
			switch(cells.getType()) {
				case ACC:
					scope.append(new CGIAsmMv("mov", "r26", "r16"));
					scope.append(new CGIAsmMv("mov", "r27", "r17"));
					break;
				case ARRAY:
					// Адрес уже в X
					break;
				case REG:
					scope.append(new CGIAsmMv("mov", "r26", "r" + cells.getId(0x00)));
					if(0x01 == getRefSize()) {
						scope.append(new CGIAsmLd("ldi", "r27", "0"));
					}
					else {
						scope.append(new CGIAsmMv("mov", "r27", "r" + cells.getId(0x01)));
					}
					break;
				case ARGS:
				case STACK_FRAME:
					scope.append(new CGIAsmIReg('y', true, "r26", cells.getId(0), getCurBlockScope(scope), (CGBlockScope)cells.getObject(),
												CGCells.Type.ARGS == cells.getType()));
					if(0x01 == getRefSize()) {
						scope.append(new CGIAsmLd("ldi", "r27", "0x00"));
					}
					else {
						scope.append(new CGIAsmIReg('y', true, "r27", cells.getId(1), getCurBlockScope(scope), (CGBlockScope)cells.getObject(),
													CGCells.Type.ARGS == cells.getType()));
					}
					break;
				case HEAP:
					if(0x01 == getRefSize()) {
						scope.append(new CGIAsmIReg('z', true, "r26", cells.getId(0)));
						scope.append(new CGIAsmLd("ldi", "r27", "0x00"));
					}
					else {
						scope.append(new CGIAsmIReg('z', true, "j8b_atom", cells.getId(0)));
						scope.append(new CGIAsmIReg('z', true, "r27", cells.getId(1)));
						scope.append(new CGIAsmMv("mov", "r26", "j8b_atom"));
					}
					break;
				case STAT:
					if(0x01 == getRefSize()) {
						scope.append(new CGIAsmLd("lds", "r26", "_OS_STAT_POOL" + cells.getId(0)));
						scope.append(new CGIAsmLd("ldi", "r27", "0x00"));
					}
					else {
						scope.append(new CGIAsmLd("lds", "j8b_atom", "_OS_STAT_POOL+" + cells.getId(0)));
						scope.append(new CGIAsmLd("lds", "r27", "_OS_STAT_POOL+" + cells.getId(1)));
						scope.append(new CGIAsmMv("mov", "r26", "j8b_atom"));
					}
					break;
				case STACK:
					scope.append(new CGIAsm("pop", "r26"));
					scope.append(new CGIAsm("pop", "r27"));
					break;
				default:
					throw new CompileException("Unsupported cell type:" + cells.getType());
			}
		}

		//TODO Добавить статическую реализацию(кода размер известен на уровне компиляции)
		RTOSLibs.ARR_REFCOUNT.setRequired();
		if(isInc || !(cells instanceof CGArrCells) || !((CGArrCells)cells).canComputeStatic()) {
			scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_arr_refcount_" + (isInc ? "inc" : "dec"), true));
		}
		else {
			int size = ((CGArrCells)cells).computeStaticSize();
			scope.append(new CGIAsmLd("ldi", "r16", Long.toString(size&0xff)));
			scope.append(new CGIAsmLd("ldi", "r17", Long.toString((size>>0x08)&0xff)));
			scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_arr_refcount_dec_const", true));
		}

		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}

	@Override
	public void eInstanceof(CGScope scope, VarType type) throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";eInstanceOf '" + type + "'"));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
		RTOSLibs.INCTANCEOF.setRequired();
		
		if(0x04==acc.getBytes()) scope.append(new CGIAsmMv("mov", "j8b_atom", "r19"));
		scope.append(new CGIAsmLd("ldi", "r19", Long.toString(type.getId())));
		scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_instanceof_nr", true));
		if(0x04==acc.getBytes()) scope.append(new CGIAsmMv("mov", "r19", "j8b_atom"));
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}
	
	@Override
	public void eTry(CGBlockScope blockScope, List<Case> cases, CGBlockScope defaultBlockScope) {
		//System.out.println("CG:try, block:" + blockScope + ", casesBlocks:" + cases + ", defaultBlock:" + defaultBlockScope);
	}
	@Override
	public void eCatch(CGScope scope) throws CompileException {
		scope.append(new CGIAsm("clt")); // Исключение обработано
	}
	
	@Override
	public CGIContainer eReturn(CGScope scope, VarType retType, CGLabelScope lScope) throws CompileException {
		CGIContainer result = new CGIContainer();

		if(VERBOSE_LO <= verbose) result.append(new CGIText(";return [" + retType + "] " + (null==lScope ? "" : lScope)));
		
		if(VarType.VOID!=retType) {
			int size = (-1==retType.getSize() ? refSize : retType.getSize());
			if(acc.getBytes()>size) {
				result.append(new CGIText(";TODO check acc overflow: " + acc + ", expected size:" + size));
			}
			if(retType.isFixedPoint()) {
				acc.setFixed();
			}
			else {
				acc.setBytes(size);
			}
			result.append(Utils.accResize(acc, verbose));
		}
		
		if(null==lScope) {
			result.append(new CGIAsm("ret"));			
		}
		else {
			result.append(jump(null, lScope));
		}
		
		if(null!=scope) scope.append(result);
		return result;
	}
	
	@Override
	public void eThrow(CGScope scope, int exceptionId, boolean isMethodLeave, CGLabelScope lbScope, boolean withCode, ExcsThrowPoint point)
																																	throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(	";eThrow exId:" + exceptionId + ", leave " + (isMethodLeave ? "method" : "try") +
															(withCode ? " [with code]" : "")));
		
		setFeature(RtosFeature.OS_FT_ETRACE);
		RTOSLibs.ETRACE_ADD.setRequired();
		
		scope.append(new CGIAsmLd("ldi", "r16", Integer.toString(exceptionId)));
		if(!withCode) {
			scope.append(new CGIAsmLd("ldi", "r17", "0x00"));
		}

		CGIContainer cont7b = new CGIContainer();
		// Нельзя применять CGAsmLd, иначе оптимизатор вырежет 'лишний' ldi
		cont7b.append(new CGIAsm("ldi", "r18," + (point.getId()&0x7f)));
		CGIContainer cont15b = new CGIContainer();
		cont15b.append(new CGIAsm("ldi", "r18,low(" + (point.getId()&0x7fff) + ")"));
		cont15b.append(new CGIAsm("ldi", "r19,high(" + (point.getId()&0x7fff) + ")"));
		scope.append(point.makeContainer(cont7b, cont15b));
		scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_etrace_addfirst", true));
		
		if(isMethodLeave) {
			scope.append(new CGIAsm("set")); // При выходе из метода включаем флаг T, он занят для блокировки диспетчера, но это не существенно
		}
		jump(scope, lbScope);
	}
	
	@Override
	public void throwCheck(CGScope scope, List<Pair<CGLabelScope, Set<Integer>>> exceptionHandlers, CGLabelScope endLbScope, ExcsThrowPoint point)
																																	throws CompileException {
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";throwsCheck"));
		
		setFeature(RtosFeature.OS_FT_ETRACE);
		
		CGLabelScope lbSkipThrow = new CGLabelScope(null, genId(), LabelNames.THROW_SKIP, true);
		scope.append(new CGIAsmCondJump("brtc", lbSkipThrow));

		// Необходимо добавлять точку в трассировку в любом случае
		RTOSLibs.ETRACE_ADD.setRequired();
		CGIContainer cont7b = new CGIContainer();
		cont7b.append(new CGIAsm("ldi", "r18," + (point.getId()&0x7f)));
		CGIContainer cont15b = new CGIContainer();
		cont15b.append(new CGIAsm("ldi", "r18,low(" + (point.getId()&0x7fff) + ")"));
		cont15b.append(new CGIAsm("ldi", "r19,high(" + (point.getId()&0x7fff) + ")"));
		scope.append(point.makeContainer(cont7b, cont15b));
		scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_etrace_add", true));
		
		boolean exceptionhandled = false;
		for(Pair<CGLabelScope, Set<Integer>> pair : exceptionHandlers) {
			if(null==pair.getV()) {
				jump(scope, pair.getK());
				exceptionhandled = true;
				break;
			}
			
			List<Integer> ids = new ArrayList<>(pair.getV());
			Collections.sort(ids);
			for(Integer id : ids) {
				scope.append(new CGIAsm("cpi", "r16," + id));
				scope.append(new CGIAsmCondJump("breq", pair.getK()));
			}
		}
		
		if(!exceptionhandled) {
/*			RTOSLibs.ETRACE_ADD.setRequired();
			CGIContainer cont7b = new CGIContainer();
			cont7b.append(new CGIAsm("ldi", "r18," + (point.getId()&0x7f)));
			CGIContainer cont15b = new CGIContainer();
			cont15b.append(new CGIAsm("ldi", "r18,low(" + (point.getId()&0x7fff) + ")"));
			cont15b.append(new CGIAsm("ldi", "r19,high(" + (point.getId()&0x7fff) + ")"));
			scope.append(point.makeContainer(cont7b, cont15b));
			scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_etrace_add", true));*/
			jump(scope, endLbScope);
		}
		scope.append(lbSkipThrow);
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";throwsCheck end"));
	}

	@Override
	public void exTypeIdToAcc(CGScope scope) throws CompileException {
		acc.setSize(VarType.BYTE);
		scope.append(new CGIAsmLd("lds", "r"+REG_ACCUM_L, "_os_etrace_buffer+0x00"));
	}
	@Override
	public void exCodeToAcc(CGScope scope) throws CompileException {
		acc.setSize(VarType.BYTE);
		scope.append(new CGIAsmLd("lds", "r"+REG_ACCUM_L, "_os_etrace_buffer+0x01"));
	}
	@Override
	public void exCodeToAccH(CGScope scope, long numValue) throws CompileException {
		scope.append(new CGIAsmLd("ldi", "r"+REG_ACCUM_H, Long.toString(numValue)));
	}
	@Override
	public void cstrLenToAcc(CGScope scope, CGCells cells) throws CompileException {
		if(VERBOSE_LO<=verbose) scope.append(new CGIText(";cstrLenToAcc, cells:" + cells.toString()));
		RTOSLibs.CSTR_LEN.setRequired();
		cellsToCells(scope, new CGCells(CGCells.Type.ACC), VarType.SHORT, cells, VarType.SHORT, null);
		scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_cstr_len", true));
	}
	@Override
	public void classIdToAcc(CGScope scope, CGCells refCells) throws CompileException {
		acc.setBytes(refSize);
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";classIdToAcc, cells:" + refCells.toString()));
		if(CGCells.Type.HEAP==refCells.getType()) {
			scope.append(new CGIAsmIReg('z', true, "r"+REG_ACCUM_L, refCells.getId(0)));
			scope.append(new CGIAsmIReg('z', true, "r"+REG_ACCUM_H, refCells.getId(1)));
		}
		else if(CGCells.Type.ARGS==refCells.getType() || CGCells.Type.STACK_FRAME==refCells.getType()) {
			scope.append(new CGIAsmIReg('y', true, "r"+REG_ACCUM_L, refCells.getId(0),
						getCurBlockScope(scope), (CGBlockScope)refCells.getObject(),
						CGCells.Type.ARGS==refCells.getType()));
			scope.append(new CGIAsmIReg('y', true, "r"+REG_ACCUM_H, refCells.getId(1),
						getCurBlockScope(scope), (CGBlockScope)refCells.getObject(),
						CGCells.Type.ARGS==refCells.getType()));
		}
		else {
			throw new CompileException("classIdToAcc - unsupported cells type:" + refCells.getType());
		}
	}
	
	@Override
	public void classTypeIdToAcc(CGScope scope, CGCells refCells) throws CompileException {
		acc.setBytes(refSize);
		if(VERBOSE_LO <= verbose) scope.append(new CGIText(";classTypeIdToAcc, cells:" + refCells.toString()));
		if(CGCells.Type.HEAP==refCells.getType()) {
			RTOSLibs.CLASS_TYPEID.setRequired();
			scope.append(new CGIAsmIReg('z', true, "r"+REG_ACCUM_L, refCells.getId(0)));
			scope.append(new CGIAsmIReg('z', true, "r"+REG_ACCUM_H, refCells.getId(1)));
			scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_class_typeid", true));
		}
		else {
			throw new CompileException("classTypeIdToAcc - unsupported cells type:" + refCells.getType());
		}
	}

	@Override
	public void terminate(CGScope scope, RTOSHaltMode okMode, RTOSHaltMode errMode, boolean excsCheck) throws CompileException {
		scope.append(new CGLabelScope(null, -1, LabelNames.ENDPOINT, true));

		if(!excsCheck) {
			if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) {
				// При многопоточности мы должны завершить поток, если нет ошибок
				//TODO Вероятно потом стоит добавить переход на процедуру останова в диспетчере, когда все нити будут завершены
				scope.append(new CGIAsm("ret"));
			}
			else {
				scope.append(new CGIAsmJump(JUMP_INSTR, okMode.getProcName(), true));
			}
		}
		else {
			CGLabelScope lbScope = new CGLabelScope(null, genId(), LabelNames.SKIP, true);
			scope.append(new CGIAsmCondJump("brts", lbScope));
			scope.append(new CGIAsmJump(JUMP_INSTR, okMode.getProcName(), true));
			scope.append(lbScope);
//TODO Нужна STDOUT FEATURE
			if(device.containsParam(RtosParam.STDIO_PORT)) {
				RTOSLibs.ETRACE_OUT.setRequired();
				scope.append(new CGIAsmCall(CALL_INSTR, "j8bproc_etrace_out", true));
			}
			scope.append(new CGIAsmJump(JUMP_INSTR, errMode.getProcName(), true));
		}
	}

	@Override
	public int getRefSize() {
		return refSize;
	}
	
	@Override
	public int getCallSize() {
		return defJmp ? 0x02 : 0x01;
	}
	@Override
	public int getCallStackSize() {
		return 0x02;
	}

	@Override
	public HashMap<Byte, RegPair> buildRegsPool() {
		HashMap<Byte, RegPair> result = new HashMap<>();
		//TODO X также задействован в AST inlining(более приоритетно)
		//if(CodeGenerator.arraysUsage) {
			//Используем укороченный пул с резервированием X для массивов
			for(byte b : usableRegs) {result.put(b, new RegPair(b));}
		//}
		//else {
		//	for(byte b : usableRegs) {result.add(new RegPair(b));}
		//}
		return result;
	}
	
	@Override
	public String getVersion() {
		return VERSION;
	}

	@Override
	public void normalizeIRegConst(CGMethodScope mScope) throws CompileException {
		List<CGItem> list = new ArrayList<>();
		treeToList(mScope, list);

		// Структура стека:
		// 2B-индексный регистр Z хранящий адрес HEAP вызывающего
		// xB-параметры												-_mScope.getArgsStackSize()
		// 2B-адрес возврата из вызываемой процедуры                -\__0x04;
		// 2B-индексный регистр Y хранящий адрес стека вызывающего  -/
		// xB-переменные вызываемого метода (новый Y хранит этот адрес-TOOD проверить)
		
		int yOffset = mScope.getArgsStackSize() + 0x04; // Смещение указывает на начало параметров
		int zOffset = 0;
		
		for(CGItem item : list) {
			if(item instanceof CGIAsmIReg) {
				CGIAsmIReg instr = (CGIAsmIReg)item;
				// Обрабатываем только переменные не трогая параметры
				if('y'==instr.getIreg()) {
					if(!instr.isArg()) {
						int varsSize=mScope.getArgsStackSize() + 0x04;
						// Для каждой инструкции перебираю все родительские блоки суммируя размер переменных в стеке
						for(CGBlockScope bScope : mScope.getBlockScopes()) {
							if(bScope == instr.getVarBlockScope()) break;
							varsSize += bScope.getVarsStackSize();
						}
						instr.setOffset(varsSize + instr.getOffset()); // Т.е. считаем что Y содержит адрес начала параметров
					}
				}
			}
		}
		
		for(CGItem item : list) {
			if(item instanceof CGIAsmIReg) {
				CGIAsmIReg instr = (CGIAsmIReg)item;
				if('y'==instr.getIreg()) {
					int offset = MAX_IREG_OFFSET-instr.getOffset();
					if(MIN_IREG_OFFSET>offset) {
						instr.getPrefCont().append(new CGIRAsm("sbiw", "yl", "" + (offset*(-1))));
						instr.setOffset(0);
						instr.getPostCont().append(new CGIRAsm("adiw", "yl", "" + (offset*(-1))));
					}
					else if(MAX_IREG_OFFSET<offset) {
						//TODO пригодится когда начну выделять свой фремй стека для каждого блока
						instr.getPrefCont().append(new CGIRAsm("adiw", "yl", "" + offset));
						instr.setOffset(0);
						instr.getPostCont().append(new CGIRAsm("sbiw", "yl", "" + offset));
					}
					else {
						instr.setOffset(offset);
					}
				}
				//TODO сделать для Z
			}
		}
	}

	@Override
	public void flashDataToArr(CGScope scope, DataSymbol symbol, int offset) throws CompileException {
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("set"));
		RTOSLibs.ROM_READ16.setRequired();
		scope.append(new CGIAsm("push", "zl"));
		scope.append(new CGIAsm("push", "zh"));
		scope.append(new CGIAsmLdLabel("ldi", "zl", "low(" + symbol.getLabel() + "*2)"));
		scope.append(new CGIAsmLdLabel("ldi", "zh", "high(" + symbol.getLabel() + "*2)"));
		scope.append(new CGIAsmLd("ldi", "r16", "low(" + symbol.getSize() + ")"));
		scope.append(new CGIAsmLd("ldi", "r17", "high(" + symbol.getSize() + ")"));
		scope.append(new CGIAsmCall(CALL_INSTR, "os_rom_read16_nr", true));
		scope.append(new CGIAsm("pop", "zh"));
		scope.append(new CGIAsm("pop", "zl"));
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) scope.append(new CGIAsm("clt"));
	}

	@Override
	public int getThreadHeaderSize() {
		// Стандартный заголовок + блок для нити + блок для сохранения 16 старших регистров + SREG + ret point + timestamp + resource id
		return CLASS_HEADER_SIZE + 0x07 + 0x10 + 0x01 + 0x02 + 0x02 + 0x02;
	}

	@Override
	public int getTimerHeaderSize() {
		 // Стандартный заголовок + блок для нити + блок для сохранения 16 старших регистров + SREG + ret point + timestamp + period
		return CLASS_HEADER_SIZE + 0x07 + 0x10 + 0x01 + 0x02 + 0x02 + 0x02;
	}
	
	@Override
	public int getCallbackTypeBitPos() {
		// Для маленьких чипов (RAM и Flash <= 32КБ) адреса укладываются в 15 бит.
		// Старший (15-й) бит short-указателя становится признаком адреса статического метода во Flash.
		if(device.getRamSize()<=0x8000 && device.getFlashSize()<=0x8000) return 15;
		// Для средних чипов (до 8МБ) расширяем указатель до 3 байт, маркер - в 23-й бит.
		if(device.getRamSize()<=0x800000 && device.getFlashSize()<=0x800000) return 23;
		// Для "жирных" чипов используем 4-байтовый указатель с маркером в 31-м бите.
		return 31;
		//Для других платформ - при общем адресном пространстве возвращаем 0 - рантайм сам определит тип адреса
	}
}
