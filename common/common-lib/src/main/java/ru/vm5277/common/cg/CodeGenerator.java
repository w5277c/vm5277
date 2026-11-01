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

package ru.vm5277.common.cg;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import ru.vm5277.common.cg.scopes.CGClassScope;
import ru.vm5277.common.cg.scopes.CGInterfaceScope;
import ru.vm5277.common.cg.scopes.CGExpressionScope;
import ru.vm5277.common.cg.scopes.CGVarScope;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.cg.scopes.CGBlockScope;
import ru.vm5277.common.cg.scopes.CGMethodScope;
import ru.vm5277.common.cg.items.CGItem;
import ru.vm5277.common.cg.items.CGIText;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import ru.vm5277.common.Device;
import ru.vm5277.common.ExcsThrowPoint;
import ru.vm5277.common.ImplementInfo;
import ru.vm5277.common.LabelNames;
import ru.vm5277.common.NativeBinding;
import ru.vm5277.common.lexer.Operator;
import ru.vm5277.common.Pair;
import ru.vm5277.common.enums.RtosFeature;
import ru.vm5277.common.enums.RTOSLibs;
import ru.vm5277.common.enums.RtosParam;
import ru.vm5277.common.cg.scopes.CGCellsScope;
import ru.vm5277.common.cg.scopes.CGFieldScope;
import ru.vm5277.common.cg.scopes.CGLabelScope;
import ru.vm5277.common.compiler.Case;
import static ru.vm5277.common.cg.OperandType.LITERAL;
import ru.vm5277.common.cg.items.CGIContainer;
import ru.vm5277.common.cg.scopes.CGCommandScope;
import ru.vm5277.common.cg.scopes.CGLoopBlockScope;
import ru.vm5277.common.cg.scopes.CGTryBlockScope;
import ru.vm5277.common.enums.OptimizationType;
import ru.vm5277.common.VarType;
import ru.vm5277.common.cg.items.CGIAsm;
import ru.vm5277.common.cg.items.CGIMeta;
import ru.vm5277.common.cg.scopes.CGCondBlockScope;
import ru.vm5277.common.cg.scopes.CGMethodCallExpressionScope;
import ru.vm5277.common.enums.InstanceType;
import ru.vm5277.common.enums.J8BException;
import ru.vm5277.common.enums.RTOSHaltMode;
import ru.vm5277.common.exceptions.CompileException;
import ru.vm5277.common.lexer.SourcePosition;
import ru.vm5277.common.messages.MessageContainer;

public abstract class CodeGenerator extends CGScope {
	protected	static	final	String						GPIO_REGEX			= "P[A-Z][0-7]";
	protected			final	Device						device;
	protected			final	Set<RtosFeature>			rtosFeatures		= new HashSet<>();
	protected			final	Set<String>					includes			= new HashSet<>();
	//protected			final	Map<Integer, CGLabelScope>	labels				= new HashMap<>();
	protected			final	TargetInfoBuilder			targetInfoBuilder;
	protected					CodeOptimizer				codeOptimizer;
	protected					CodeFixer					codeFixer;
	protected					CodeExcsChecker				codeExcsChecker;
	protected	static	final	Map<Integer, DataSymbol>	flashData			= new HashMap<>();
	protected	static	final	Map<String, Integer>		flashStrings		= new HashMap<>();
//	protected					CGScope						scope				= null;
	protected					int							refSize				= 0x02;
	protected					CGAccum						acc;
	public		final	static	int							ARRAY_1D_HEADER_SIZE= 0x05;
	public				static	int							CLASS_HEADER_SIZE	= 0x05;
	protected			static	boolean						arraysUsage			= false;
	private				static	int							statPoolSize		= 0;	// Блок для хранения статических полей классов
	private						CGIContainer				staticInitContainer	= new CGIContainer();
	protected	final	static	Set<String>					SUPPORTED_FUNCT		= new HashSet<>();
	public				static	byte[]						accRegs;
	public				static	byte[]						arrRegs;
	public				static	byte[]						stackRegs;
	public				static	byte[]						heapRegs;
	protected					Pair<VarType, Boolean>		castPair			= null;
	private		final			Map<String, Integer>		staticFields		= new HashMap<>();
	private		final			Map<String, Integer>		constants			= new HashMap<>();
	
	public CodeGenerator(Device device) {
		this.device = device;

		Long tmp = device.getDefNum("SRAM_SIZE");
		if(null!=tmp) {
			refSize = (256>=tmp ? 1 : 2);
		}

		this.acc = new CGAccum(refSize);
		
		targetInfoBuilder = new TargetInfoBuilder(rtosFeatures);
	}
	
	public CGClassScope enterClass(CGScope cgScope, SourcePosition sp, VarType type, String name, List<ImplementInfo> impl, InstanceType instType) {
		return new CGClassScope(this, cgScope, sp, genId(), type, name, impl, instType);
	}
	public CGInterfaceScope enterInterface(CGScope cgScope, SourcePosition sp, VarType type, String name) {
		return new CGInterfaceScope(this, cgScope, sp, genId(), type, name);
	}
	public CGMethodScope enterConstructor(CGScope cgScope, SourcePosition sp) {
		return new CGMethodScope(this, (CGClassScope)cgScope, sp, genId(), null, 0, ((CGClassScope)cgScope).getName());
	}
	public CGMethodScope enterMethod(CGScope cgScope, SourcePosition sp, VarType type, String name) {
		int size = (-1 == type.getSize() ? refSize : type.getSize());
		return new CGMethodScope(this, cgScope, sp, genId(), type, size, name);
	}
	public CGBlockScope enterBlock(CGScope cgScope, SourcePosition sp, boolean isTry, boolean hasFinally, String comment) {
		return isTry ? new CGTryBlockScope(this, cgScope, sp, genId(), hasFinally, comment) : new CGBlockScope(this, cgScope, sp, genId(), comment);
	}
	public CGBlockScope enterLoopBlock(CGScope cgScope, SourcePosition sp, String comment) {
		return new CGLoopBlockScope(this, cgScope, sp, genId(), comment);
	}
	public CGBlockScope enterCondBlock(CGScope cgScope, SourcePosition sp, String comment) {
		return new CGCondBlockScope(this, cgScope, sp, genId(), comment);
	}
	public CGVarScope enterLocal(CGScope cgScope, SourcePosition sp, VarType type, int size, boolean isConstant, String name) throws CompileException {
		return new CGVarScope(cgScope, sp, genId(), type, size, isConstant, name);
	}
	public CGFieldScope enterField(CGScope cgScope, SourcePosition sp, VarType type, boolean isStatic, boolean isConstant, String name)
																																	throws CompileException {
		return new CGFieldScope(cgScope, sp, genId(), type, (-1 == type.getSize() ? refSize : type.getSize()), isStatic, isConstant, name);
	}
	public CGExpressionScope enterExpression(CGScope parentScope, SourcePosition sp, CGScope oldScope, String name) {
		return new CGExpressionScope(parentScope, sp, oldScope, name);
	}
	public CGMethodCallExpressionScope enterMethodCallExpression(CGScope parentScope, SourcePosition sp, CGScope oldScope, String name) {
		return new CGMethodCallExpressionScope(parentScope, sp, oldScope, name);
	}

	public CGCellsScope enterArrayExpression(CGScope cgScope, SourcePosition sp, VarType type, int size, final CGCells cells) {
		return new CGCellsScope(cgScope, sp, genId(), type, size, "arrExpr") {
			@Override
			public CGCells getCells() {return cells;}
		};
	}
	public CGCommandScope enterCommand(CGScope cgScope, SourcePosition sp, String name) {
		return new CGCommandScope(this, cgScope, sp, name);
	}

	public DataSymbol defineData(int resId, int size, Object obj) {
		if(obj instanceof String) {
			Integer strResId = flashStrings.get((String)obj);
			if(null!=strResId) {
				return flashData.get(strResId);
			}
		}
		
		DataSymbol ds = new DataSymbol(resId, "j8bD" + resId, size, obj);
		flashData.put(resId, ds);
		if(obj instanceof String) { //TODO расширить и для других объектов
			flashStrings.put((String)obj, resId);
		}
		return ds;
	}

	public TargetInfoBuilder getTargetInfoBuilder() {
		return targetInfoBuilder;
	}
	
	public abstract CGIContainer jump(CGScope scope, CGLabelScope lScope) throws CompileException;
	public abstract CGIContainer call(CGScope scope, CGLabelScope lScope) throws CompileException;
	public abstract void cellsToCells(CGScope scope, CGCells leftCells, VarType leftType, CGCells rightCells, VarType rigthType, VarType castType) throws CompileException;
	
	public abstract void computeArrCellAddr(CGScope scope, CGCells arrAddrCells, CGArrCells arrCells, CGExcs excs) throws CompileException;
	public abstract void computeArrViewCellsAddr(CGScope scope, CGCells arrAddrCells, CGArrCells arrCells, CGExcs excs) throws CompileException;
	public abstract void accToArr(CGScope scope, CGArrCells arrScope) throws CompileException;
	public abstract void flashDataToArr(CGScope scope, DataSymbol symbol, int offset) throws CompileException;
	public abstract void cellsToArrReg(CGScope cgScope, CGCells cells) throws CompileException;
	public abstract void arrSizetoAcc(CGScope cgScope, boolean exactlyArray) throws CompileException;
	public abstract void accToArrReg(CGScope scope) throws CompileException;
	public abstract void cstrLenToAcc(CGScope scope, CGCells cells) throws CompileException;
	public abstract void setHeapReg(CGScope scope, CGCells cells) throws CompileException;
	public abstract void cellsAction(CGScope scope, CGCells leftCells, VarType leftType, Operator op, CGCells rightCells, VarType rightType, VarType castType, CGExcs excs) throws CompileException;
	public abstract void cellsCpCells(CGScope scope, CGCells leftCells, VarType leftType, CGCells rightCells, VarType rigthType, Operator op, boolean isNot, boolean isOr, CGBranch branchScope) throws CompileException;
	public abstract void boolAccCond(CGScope scope, CGBranch branchScope, boolean byBit0) throws CompileException;
	public abstract void boolFlagCond(CGScope scope, boolean inverted, CGBranch branchScope) throws CompileException;
	public abstract	CGIContainer pushAccBE(CGScope scope, int size, boolean strong) throws CompileException;
	public abstract	CGIContainer pushAccLE(CGScope scope, int size) throws CompileException;
	public abstract	void popAccBE(CGScope scope, int size) throws CompileException;
	public abstract	CGIContainer pushHeapReg(CGScope scope) throws CompileException;
	public abstract	CGIContainer popHeapReg(CGScope scope) throws CompileException;
	public abstract	CGIContainer pushStackReg(CGScope scope)throws CompileException;
	public abstract	CGIContainer popStackReg(CGScope scope) throws CompileException;
	public abstract	CGIContainer pushArrReg(CGScope scope) throws CompileException;
	public abstract	CGIContainer popArrReg(CGScope scope) throws CompileException;
	public abstract	CGIAsm pushReg(byte reg) throws CompileException;
	public abstract	CGIAsm popReg(byte reg) throws CompileException;
	public abstract void pushMethodReference(CGScope cgScope, CGLabelScope label) throws CompileException;
	public abstract void thisToAcc(CGScope scope) throws CompileException;
	public abstract void pushLabel(CGScope scope, String label, int callbackTypeBitPos) throws CompileException;
	public abstract void updateClassRefCount(CGScope scope, CGCells cells, boolean isInc) throws CompileException;
	public abstract void updateArrRefCount(CGScope cgScope, CGCells cells, boolean isInc) throws CompileException;
	public abstract void methodInvoke(CGScope scope, CGLabelScope lbScope, String signature, VarType type, boolean isStatic) throws CompileException;
	public abstract void invokeInterfaceMethod(CGScope scope, String className, String methodName, VarType type, VarType[] types, VarType ifaceType, int methodSN) throws CompileException;

	public abstract void invokeConstr(CGScope scope, CGLabelScope lScope) throws CompileException;	
	
	//TODO добавить необходимые прамаметры
	public abstract NativeBinding nativeMethodInit(CGScope scope, String signature) throws CompileException;
	public abstract void nativeMethodSetArg(CGScope scope, String signature, List<Byte> storedRegs, int index, boolean isFixed) throws CompileException;
	public abstract void nativeMethodInvoke(CGScope scope, NativeBinding nb, String signature, List<Byte> storedRegs, VarType type, boolean sendThis) throws CompileException;
	public abstract boolean functApply(CGScope scope, String funct, long[] constants) throws CompileException;
	public abstract void eInstanceof(CGScope scope, VarType type) throws CompileException;
	public abstract void eUnary(CGScope scope, Operator op, CGCells cells, boolean toAccum, boolean isFixed, VarType castType, CGExcs excs) throws CompileException;
	
	//TODO набор методов для реализации команд if, switch, for, loop и .т.д
	public abstract CGIContainer eNewInstance(CGScope scope, int fieldsSize, CGLabelScope iidLabel, VarType type, InstanceType instType, CGIContainer postfixCont, CGExcs excs) throws CompileException;
	public abstract void eNewArray(CGScope scope, VarType type, int depth, int[] cDims, CGExcs excs) throws CompileException;
	public abstract void eNewArrView(CGScope scope, int depth, CGExcs excs) throws CompileException;
	public abstract void eTry(CGBlockScope blockScope, List<Case> cases, CGBlockScope defaultBlockScope);
	public abstract void eCatch(CGScope scope) throws CompileException;
	public abstract CGIContainer eReturn(CGScope scope, VarType retType, CGLabelScope lScope) throws CompileException;
	public abstract CGIContainer finMethod(VarType type, int argsSize, int varsSize, boolean stackUsage) throws CompileException;

	public abstract void eThrow(CGScope cgs, int exceptionId, boolean isMethodLeave, CGLabelScope lbScope, boolean withCode, ExcsThrowPoint point) throws CompileException;
	public abstract void throwCheck(CGScope scope, List<Pair<CGLabelScope, Set<Integer>>> exceptionHandlers, CGLabelScope methodEndLbScope,
									ExcsThrowPoint point) throws CompileException;
	public abstract void terminate(CGScope scope, RTOSHaltMode okMode, RTOSHaltMode errMode, boolean excsCheck) throws CompileException;
	
	public abstract int getCallSize();
	public abstract int getCallStackSize();
	public abstract HashMap<Byte, RegPair> buildRegsPool();
	public abstract CGIContainer pushConst(CGScope scope, int size, long value, boolean isFixed) throws CompileException;
	public abstract CGIContainer pushCells(CGScope scope, int size, CGCells cells) throws CompileException;
//	public abstract void setValueByIndex(Operand op, int size, List<Byte> tempRegs) throws CompileException;
	public abstract void stackPrepare(CGIContainer scope, boolean firstBlock, int argsSize, int varsSize, boolean asCallback, CGExcs excs) throws CompileException;
	public abstract CGIContainer blockFree(int varsSize) throws CompileException ;
	public abstract void normalizeIRegConst(CGMethodScope mScope) throws CompileException;
	public abstract String getVersion();
	public abstract void exTypeIdToAcc(CGScope scope) throws CompileException;
	public abstract void exCodeToAcc(CGScope scope) throws CompileException;
	public abstract void exCodeToAccH(CGScope scope, long numValue) throws CompileException;
	public abstract void classIdToAcc(CGScope scope, CGCells refCells) throws CompileException;
	public abstract void classTypeIdToAcc(CGScope scope, CGCells refCells) throws CompileException;
	public abstract int getThreadHeaderSize();
	public abstract int getTimerHeaderSize();
	// Сообщает фронтенд-кодогенератору, нужно ли (значение > 0) передавать признак HEAP/адрес статического метода в параметре с типом NativeCallback,
	// и если нужно, то в каком бите (номер бита). Для чипов с непересекающимися пространствами возвращает 0.
	public abstract int getCallbackTypeBitPos();


	public int getRefSize() {
		return refSize;
	}

	public Device getDevice() {
		return device;
	}
	
	public boolean isSupportedFunct(String functName) {
		return null==functName ? false : SUPPORTED_FUNCT.contains(functName.toLowerCase());
	}
	
	public void setFeature(RtosFeature feature) {
		rtosFeatures.add(feature);
	}
	public void resetFeature(RtosFeature feature) {
		rtosFeatures.remove(feature);
	}
	
	public void includeFunct(NativeBinding nb) {
		if(!"null".equals(nb.getRTOSFilePath())) {
			includes.add(nb.getRTOSFilePath());
		}
		if(null != nb.getRTOSFeatures()) {
			for(RtosFeature feature : nb.getRTOSFeatures()) {
				setFeature(feature);
			}
		}
	}

	
	protected long getNum(Operand op) throws CompileException {
		switch(op.getOperandType()) {
			case LITERAL:
				if(op.getValue() instanceof Character) {
					return (long)(Character)op.getValue();
				}
				return ((Number)op.getValue()).longValue();
			case LITERAL_FIXED:
				return ((Number)op.getValue()).longValue();
			default: throw new CompileException("CG: getNum, unsupported operand:" + op);
		}
	}

	protected CGCellsScope getVarField(CGScope scope, int resId) throws CompileException {
		if(scope instanceof CGVarScope && scope.getResId() == resId) return (CGCellsScope)scope;
		if(scope instanceof CGFieldScope && scope.getResId() == resId) return (CGCellsScope)scope;
		CGCellsScope result = null;
		
		CGBlockScope bScope = (CGBlockScope)scope.getScope(CGBlockScope.class);
		if(null != bScope) {
			result = bScope.getVar(resId);
		}
		if(null == result) {
			CGClassScope cScope = (CGClassScope)scope.getScope(CGClassScope.class);
			result = cScope.getField(resId);
		}
		if(null == result) {
			throw new CompileException("CG: getNum, can't access to method scope, for resId:" + resId);
		}
		return result;
	}
	
	public void build(VarType classType, int fieldsSize, CGExcs excs) throws CompileException {
		append(new CGIText("; vm5277." + device.getUniqueName() + ", opt:" + device.getOptimizationType().toString().toLowerCase() + " v" + getVersion()));
		
		// Во время кодогенерации не знаем какие поля будут использованы в итоге, поэтому размер HEAP можно вычислить только здесь.
/*		List<CGItem> list = new ArrayList<>();
		//TODO не оптимально
		treeToList(scope, list);
		for(CGItem item : list) {
			if(item instanceof CGIConstrInit) {
				CGIConstrInit constrInit = (CGIConstrInit)item;
				CGClassScope cScope = (CGClassScope)constrInit.getMScope().getParent();
				//TODO архитектурная ошибка, формируем код различных конструкторов, в которых есть динамическое выделение памяти, а следовательно и исключения
				//При этом не учитывая контекста - формиуем вне метода в котором объявлен new
				excs.setMethodEndLabel(constrInit.getMScope().getBlockScopes().get(0).getELabel());
				constrInit.getCont().append(eNewInstance(cScope.getHeapOffset(), cScope.getIIDLabel(), cScope.getType(), false, excs));
			}
		}
*/		
		// RTOS нужно знать идентификатор DriverException чтобы формировать исключения в реализациях драйверов
		append(new CGIText(".set OS_DRIVER_EXCEPTION_ID = " + VarType.getExceptionId(J8BException.DriverException.name())));
		append(new CGIText(".set OS_BOUNDS_EXCEPTION_ID = " + VarType.getExceptionId(J8BException.BoundsException.name())));
		append(new CGIText(".set OS_NATIVE_EXCEPTION_ID = " + VarType.getExceptionId(J8BException.NativeException.name())));
		append(new CGIText(".set OS_NULL_POINTER_EXCEPTION_ID = " + VarType.getExceptionId(J8BException.NullPointerException.name())));
		
		append(new CGIText(".set OS_CALLBACK_IFACE_ID = " + VarType.fromClassName(VarType.CLASSNAME_NATIVE_CALLBACK).getId()));
		append(new CGIText(""));
		
		if(device.containsParam(RtosParam.CORE_FREQ)) {
			append(new CGIText(".equ CORE_FREQ = " + device.getParam(RtosParam.CORE_FREQ) + " ;KHz"));
		}
		if(device.containsParam(RtosParam.SOFT_RESET) && 1==(int)device.getParam(RtosParam.SOFT_RESET)) {
			rtosFeatures.add(RtosFeature.OS_FT_SOFT_RESET);
		}
		if(device.containsParam(RtosParam.BLDR_API_REUSE) && 1==(int)device.getParam(RtosParam.BLDR_API_REUSE)) {
			rtosFeatures.add(RtosFeature.OS_FT_BLDR_API_REUSE);
		}
		if(device.containsParam(RtosParam.GPIO_PIN_NOCHECK) && 1==(int)device.getParam(RtosParam.GPIO_PIN_NOCHECK)) {
			rtosFeatures.add(RtosFeature.OS_FT_GPIO_PIN_NOCHECK);
		}
		if(device.containsParam(RtosParam.ARRAY_INDEX_NOCHECK) && 1==(int)device.getParam(RtosParam.ARRAY_INDEX_NOCHECK)) {
			rtosFeatures.add(RtosFeature.OS_FT_ARRAY_INDEX_NOCHECK);
		}
		if(device.containsParam(RtosParam.MATH_OVF_NOCHECK) && 1==(int)device.getParam(RtosParam.MATH_OVF_NOCHECK)) {
			rtosFeatures.add(RtosFeature.OS_FT_MATH_OVF_NOCHECK);
		}
		if(device.containsParam(RtosParam.DIAG_MODE) && 1==(int)device.getParam(RtosParam.DIAG_MODE)) {
			rtosFeatures.add(RtosFeature.OS_FT_DIAG);
		}
		if(device.containsParam(RtosParam.ACTLED_PORT)) {
			rtosFeatures.add(RtosFeature.OS_FT_HEARTBEAT);
		}
		if(device.containsParam(RtosParam.MULTITHREADING) && 1==(int)device.getParam(RtosParam.MULTITHREADING)) {
			rtosFeatures.add(RtosFeature.OS_FT_MULTITHREADING);
		}
		if(device.containsParam(RtosParam.SHOW_WELCOME) && 1==(int)device.getParam(RtosParam.SHOW_WELCOME)) {
			rtosFeatures.add(RtosFeature.OS_FT_WELCOME);
		}
		if(device.containsParam(RtosParam.DISPATCHER_DEBUG) && 0<(int)device.getParam(RtosParam.DISPATCHER_DEBUG)) {
			rtosFeatures.add(RtosFeature.OS_FT_DISPATCHER_DEBUG);
		}

		Object obj = device.getParam(RtosParam.HALT_OK_MODE);
		RTOSHaltMode okMode = (null==obj ? RTOSHaltMode.HALT : RTOSHaltMode.values()[(Integer)obj]);
		obj = device.getParam(RtosParam.HALT_ERR_MODE);
		RTOSHaltMode errMode = (null==obj ? RTOSHaltMode.HALT : RTOSHaltMode.values()[(Integer)obj]);
		
		if(RTOSHaltMode.HALT==okMode || RTOSHaltMode.HALT==errMode) {
			RTOSLibs.MCU_HALT.setRequired();
		}
		if(RTOSHaltMode.BLINK==okMode || RTOSHaltMode.BLINK==errMode) {
			RTOSLibs.MCU_BLINK_FOREVER.setRequired();
		}
		if(RTOSHaltMode.RESET==okMode || RTOSHaltMode.RESET==errMode) {
			RTOSLibs.MCU_RESET.setRequired();
		}
		if(RTOSHaltMode.BLINK_AND_RESET==okMode || RTOSHaltMode.BLINK_AND_RESET==errMode) {
			RTOSLibs.MCU_BLINK_N_RESET.setRequired();
		}

		if(device.containsParam(RtosParam.STDIO_PORT)) {
			obj = device.getParam(RtosParam.STDIO_PORT);
			if(obj instanceof String && ((String)obj).contains("/")) {
				String parts[] = ((String)obj).toUpperCase().split("\\/", 0x02);
				if(0x02==parts.length && parts[0].trim().replaceFirst(GPIO_REGEX, "").isEmpty() && parts[1].trim().replaceFirst(GPIO_REGEX, "").isEmpty()) {
					char portLetter = parts[0].trim().charAt(0x01);
					int portNum = parts[0].trim().charAt(0x02)-'0';
					
					String constName = "PORT" + portLetter;
					Long num = device.getDefNum(constName);
					if(null==num) {
						throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
					}
					append(new CGIText(".set STDIN_PORT_REGID = " + num));

					constName = "DDR" + portLetter;
					num = device.getDefNum(constName);
					if(null==num) {
						throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
					}
					append(new CGIText(".set STDIN_DDR_REGID = " + num));

					constName = "PIN" + portLetter;
					num = device.getDefNum(constName);
					if(null==num) {
						throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
					}
					append(new CGIText(".set STDIN_PIN_REGID = " + num));

					append(new CGIText(".set STDIN_PORTNUM = " + (portLetter-'A')));
					append(new CGIText(".set STDIN_PINNUM = " + portNum));
					
					portLetter = parts[1].trim().charAt(0x01);
					portNum = parts[1].trim().charAt(0x02)-'0';
					
					constName = "PORT" + portLetter;
					num = device.getDefNum(constName);
					if(null==num) {
						throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
					}
					append(new CGIText(".set STDOUT_PORT_REGID = " + num));

					constName = "DDR" + portLetter;
					num = device.getDefNum(constName);
					if(null==num) {
						throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
					}
					append(new CGIText(".set STDOUT_DDR_REGID = " + num));

					constName = "PIN" + portLetter;
					num = device.getDefNum(constName);
					if(null==num) {
						throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
					}
					append(new CGIText(".set STDOUT_PIN_REGID = " + num));

					append(new CGIText(".set STDOUT_PORTNUM = " + (portLetter-'A')));
					append(new CGIText(".set STDOUT_PINNUM = " + portNum));
				}
				else {
					throw new CompileException("Invalid value  '" + ((String)obj) + "' for RTOSParam.STDIO_PORT");
				}
			}
			else if(obj instanceof String && ((String)obj).toUpperCase().trim().replaceFirst(GPIO_REGEX, "").isEmpty()) {
				String part = ((String)obj).toUpperCase().trim();
				char portLetter = part.charAt(0x01);
				int portNum = part.charAt(0x02)-'0';

				String constName = "PORT" + portLetter;
				Long num = device.getDefNum(constName);
				if(null==num) {
					throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
				}
				append(new CGIText(".set STDIO_PORT_REGID = " + num));

				constName = "DDR" + portLetter;
				num = device.getDefNum(constName);
				if(null==num) {
					throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
				}
				append(new CGIText(".set STDIO_DDR_REGID = " + num));

				constName = "PIN" + portLetter;
				num = device.getDefNum(constName);
				if(null==num) {
					throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
				}
				append(new CGIText(".set STDIO_PIN_REGID = " + num));

				append(new CGIText(".set STDIO_PORTNUM = " + (portLetter-'A')));
				append(new CGIText(".set STDIO_PINNUM = " + portNum));
			}
			else {
				int stdioPortId;
				try {
					stdioPortId = (obj instanceof Number ? ((Number)obj).intValue() : Integer.parseInt((String)obj));
				}
				catch(Exception ex) {
					throw new CompileException("Invalid value '" + ((String)obj) + "' for RTOSParam.STDIO_PORT");	
				}
				char portLetter = (char)('A'+(stdioPortId>>0x04));

				String constName = "PORT" + portLetter;
				Long num = device.getDefNum(constName);
				if(null==num) {
					throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
				}
				append(new CGIText(".set STDIO_PORT_REGID = " + num));

				constName = "DDR" + portLetter;
				num = device.getDefNum(constName);
				if(null==num) {
					throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
				}
				append(new CGIText(".set STDIO_DDR_REGID = " + num));

				constName = "PIN" + portLetter;
				num = device.getDefNum(constName);
				if(null==num) {
					throw new CompileException("Absent constant '" + constName + "' in assember MCU headers.");
				}
				append(new CGIText(".set STDIO_PIN_REGID = " + num));

				append(new CGIText(".set STDIO_PORTNUM = " + (stdioPortId>>0x04)));
				append(new CGIText(".set STDIO_PINNUM = " + (stdioPortId&0x07)));
			}
		}
		if(device.containsParam(RtosParam.ACTLED_PORT)) {
			append(new CGIText(".equ ACTLED_PORT = " + device.getParam(RtosParam.ACTLED_PORT)));
		}
		if(0!=statPoolSize) {
			append(new CGIText(".set OS_STAT_POOL_SIZE = " + statPoolSize));
		}
		if(rtosFeatures.contains(RtosFeature.OS_FT_ETRACE)) {
			append(new CGIText(".set OS_ETRACE_POINT_BITSIZE = " + Integer.toString(128>targetInfoBuilder.getExcsThrowPointQuantity() ? 7 : 15)));
		}

		Integer sTimerQnt = (Integer)device.getParam(RtosParam.STIMER_QNT);
		if(null!=sTimerQnt && 0!=sTimerQnt) {
			if(0>sTimerQnt) throw new CompileException("Negative soft timer quantity value:" + sTimerQnt);
			if(255<sTimerQnt) throw new CompileException("Overflow soft timer quantity :" + sTimerQnt + "(max:255)");

			append(new CGIText(".set OS_STIMER_QNT=" + sTimerQnt));
		}
		
		append(new CGIText(""));

		targetInfoBuilder.chooseExcsThrowPointContainer();
		
		if(!rtosFeatures.isEmpty()) {
			List<RtosFeature> features = new ArrayList<>(rtosFeatures);
			Collections.sort(features);
			for(RtosFeature feature : features) {
				append(new CGIText(".set " + feature + " = 1"));
			}
		}
		append(new CGIText(""));

		if(!staticFields.isEmpty()) {
			List<String> sorted = new ArrayList<>(staticFields.keySet());
			Collections.sort(sorted);
			for(String staticFiledName : sorted) {
				append(new CGIText(".EQU " + staticFiledName + " = " + staticFields.get(staticFiledName)));
			}
			append(new CGIText(""));
		}

		if(!constants.isEmpty()) {
			List<String> sorted = new ArrayList<>(constants.keySet());
			Collections.sort(sorted);
			for(String constant : sorted) {
				append(new CGIText(".EQU " + constant + " = " + constants.get(constant)));
			}
			append(new CGIText(""));
		}
		
		Set<String> included = new HashSet<>();
		String tmp = "devices/" + device.getParam(RtosParam.MCU) + ".def";
		append(new CGIText(".include \"" + tmp + "\""));
		included.add(tmp);
		tmp = "core/core.asm";
		append(new CGIText(".include \"" + tmp + "\""));
		included.add(tmp);
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_DRAM)) {
			RTOSLibs.DRAM.setRequired();
		}
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) {
			RTOSLibs.DISPATCHER.setRequired();
		}
		
		if(null!=sTimerQnt && 0<sTimerQnt) {
			RTOSLibs.SOFT_TIMER.setRequired();
		}
		
		CGIContainer rtosLibsCont = new CGIContainer();
		append(rtosLibsCont);
		
		for(String include : includes) {
			if(!included.contains(include)) {
				append(new CGIText(".include \"" + include + "\""));
			}
		}
		append(new CGIText(""));
		
		List<Integer> sorted = new ArrayList<>(flashData.keySet());
		Collections.sort(sorted);
		for(int resId : sorted) {
			DataSymbol ds = flashData.get(resId);
			append(new CGIText(ds.getLabel() + ":"));
			if(ds.getValue() instanceof String) {
				append(new CGIText(CGKOI8R.decode(ds.getValue().toString())));
			}
/*			else if(ds.getValue() instanceof Number) {
				//TODO рудимент
				StringBuilder sb = new StringBuilder(".db ");
				long value = ((Number)ds.getValue()).longValue();
				for(int i=0; i<ds.getSize(); i++) {
					sb.append((value&0xff)).append(",");
					value >>= 0x08;
				}
				sb.deleteCharAt(sb.length()-1);
				if(0 != (ds.getSize()&0x01)) sb.append(",0x00");
				append(new CGIText(sb.toString()));
			}*/
			else if(ds.getValue() instanceof byte[]) {
				StringBuilder sb = new StringBuilder(".db ");
				sb.append(String.format("0x%02x", (ds.getSize()&0xff))).append(",");
				sb.append(String.format("0x%02x", ((ds.getSize()>>8)&0xff))).append(",");
				for(byte b : (byte[])ds.getValue()) {
					sb.append(String.format("0x%02x", (b&0xff))).append(",");
				}
				sb.deleteCharAt(sb.length()-1);
				if(0 != (ds.getSize()&0x01)) sb.append(",0x00");
				append(new CGIText(sb.toString()));
			}
			else if(ds.getValue() instanceof Pair) {
				Pair pair = (Pair)ds.getValue();
				if(pair.getK() instanceof VarType) {
					StringBuilder sb = new StringBuilder();
					int size = ((VarType)pair.getK()).getSize();
					if(-1==size) size = refSize;

					// Используем только big endian исключая влияние сборщика asm
					sb.append(".db ");
					for(Long value : (ArrayList<Long>)pair.getV()) {
						for(int i=0; i<size; i++) { // Корректно для массива с типом fixed
							byte b = (byte)((value >> (i*8))&0xFF);
							sb.append(String.format("0x%02X", b));
							sb.append(",");
						}
					}
					sb.deleteCharAt(sb.length()-1);
					if(1==size && 0!=(((ArrayList<Object>)pair.getV()).size()&0x01)) {
						sb.append(",0x00");
					}
					append(new CGIText(sb.toString()));
				}
				else {
					throw new CompileException("CG: build, unsupported value:" + ds.getValue());
				}
			}
			else {
				throw new CompileException("CG: build, unsupported value:" + ds.getValue());
			}
		}
		append(new CGIText(""));
		
		append(new CGIText("Main:"));

		// Очистка статического блока выполняется самой RTOS

		append(staticInitContainer);
		
		if(rtosFeatures.contains(RtosFeature.OS_FT_MULTITHREADING)) {
			// Должен выполняться если в основном классе нет конструкторов
			CGLabelScope cgLabelScope = new CGLabelScope(null, -1, LabelNames.ENDPOINT, true);
			excs.setMethodEndLabel(cgLabelScope);
			eNewInstance(this, getThreadHeaderSize(), null, VarType.addClassName(VarType.CLASSNAME_MAIN, disabled), InstanceType.FIRST_THREAD,  null, excs);
		}
		
		append(pushHeapReg(null));
		call(this, new CGLabelScope(null, -1, LabelNames.MAIN, true));
		terminate(this, okMode, errMode, !excs.getProduced().isEmpty());

		for(RTOSLibs lib : RTOSLibs.values()) {
			if(lib.isRequired() && !included.contains(lib.getPath())) {
				included.add(lib.getPath());
				rtosLibsCont.append(new CGIText(".include \"" + lib.getPath() + "\""));
			}
		}
	}
	
	public void showScopeTree(CGScope cgScope) {
		StringBuilder sb = new StringBuilder();
		cgScope.buildScopeTree(sb, "", disabled);
		System.out.println(sb);
	}
	
	public String getAsm(CGScope cgScope, Path asmInstrPath, MessageContainer mc) throws CompileException {
		
		if(null!=codeFixer && null!=asmInstrPath) {
			List<CGItem> codeList = codeFixer.resolveInstructionsSize(cgScope, asmInstrPath, mc, (String)device.getParam(RtosParam.MCU));
			codeFixer.branchRangeFixer(codeList);

			if(OptimizationType.FRONT.getId()<device.getOptimizationType().getId()) {
				if(null!=accRegs) {
					codeOptimizer.accNarrowing(codeList, accRegs);
				}
				boolean modified = true;
				while(modified) {
					modified = false;
					codeOptimizer.removeUnusedLabels(cgScope);
					modified|=codeOptimizer.optimizeJumpInstr(codeList);
					modified|=codeOptimizer.optimizeBranchInstr(codeList);
					modified|=codeOptimizer.optimizeEmptyJumps(cgScope);
				}
			}
		}

		if(OptimizationType.FRONT.getId()<device.getOptimizationType().getId() && null!=codeOptimizer) {
			boolean modified = true;
			while(modified) {
				modified = false;
				codeOptimizer.removeUnusedLabels(cgScope);
				modified |= codeOptimizer.optimizeEmptyJumps(cgScope);
			}
			codeOptimizer.optimizeAfterJump(cgScope);
		}

		StringBuilder sb = new StringBuilder(getSource());
		sb.append(cgScope.getSource());
		return sb.toString();
	}
	
	protected boolean isEven(int reg) {
		return 0 == (reg&0x01);
	}
	
	public CodeOptimizer getOptimizer() {
		return codeOptimizer;
	}
	
	public CodeExcsChecker getExcsChecker() {
		return codeExcsChecker;
	}
	
	public static CGBlockScope getCurBlockScope(CGScope scope) {
		CGScope result = scope;
		while(null!=result && !(result instanceof CGBlockScope)) {
			result = result.getParent();
		}
		return (CGBlockScope)result;
	}

	//public void addLabel(CGLabelScope lbScope) {
	//	labels.put(lbScope.getResId(), lbScope);
	//}
	
	public static void treeToList(CGIContainer cont, List<CGItem> list) {
		treeToList(cont, list, null, true);
	}
	public static void treeToList(CGIContainer cont, List<CGItem> list, String ignoreScanTag, boolean ignoreMeta) {
		for(CGItem item : cont.getItems()) {
			if(item.isDisabled()) continue;
			if(ignoreMeta && item instanceof CGIMeta) continue;
			
			if(item instanceof CGLabelScope) {
				if(((CGLabelScope)item).isUsed()) {
					list.add(item);
				}
			}
			else if(item instanceof CGIContainer) {
				if(null != ignoreScanTag && ignoreScanTag.equalsIgnoreCase(((CGIContainer)item).getTag())) {
					// Пропускаем анализ вложенности для контейнеров с тегом(контейнер должен рассматриваться как единое целое)
					list.add(item);
				}
				else {
					//TODO убрал if(((CGIContainer)item).getItems().isEmpty()) { list.add(item); ... добавлял мусор типа CGExpressionScope, возможно что-то поломал
					if(!((CGIContainer)item).getItems().isEmpty()) {
						treeToList((CGIContainer)item, list, ignoreScanTag, ignoreMeta);
					}
				}
			}
			else if(!(item instanceof CGIText)) {
				list.add(item);
			}
		}
		if(cont instanceof CGScope && ((CGScope)cont).bottomUsed()) {
			CGScope bottom = ((CGScope)cont).getBottom();
			treeToList(bottom, list, ignoreScanTag, ignoreMeta);
		}
	}

	public static void setArraysUsage() {
		arraysUsage = true;
	}
	public static boolean isArraysUsage() {
		return arraysUsage;
	}
	
//	public CGAccum getAccum() {
//		return acc;
//	}
	
	public CGIContainer getStaticInitContaier() {
		return staticInitContainer;
	}
	
	public int getStatPoolSize() {
		return statPoolSize;
	}
	public int getAndAddStatPoolSize(int size) {
		int tmp = statPoolSize;
		statPoolSize+=size;
		return tmp;
	}
	
	public CGAccum _getAcc() {
		return acc;
	}
	public void _setAcc(CGAccum acc) {
		this.acc = acc;
	}
	
	public boolean isAccumReg(byte reg) {
		for(byte accReg : accRegs) {
			if(accReg==reg) return true;
		}
		return false;
	}
	public boolean isArrReg(byte reg) {
		for(byte arrReg : arrRegs) {
			if(arrReg==reg) return true;
		}
		return false;
	}
	public boolean isStackReg(byte reg) {
		for(byte stackReg : stackRegs) {
			if(stackReg==reg) return true;
		}
		return false;
	}

	public boolean addStaticField(String name, int offset) {
		return null==staticFields.put(name, offset);
	}

	public boolean addConstant(String name, int value) {
		return null==constants.put(name, value);
	}
}