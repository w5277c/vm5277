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

package ru.vm5277.compiler.nodes.expressions;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import ru.vm5277.common.ImplementInfo;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.DECLARE;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.POST;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.PRE;
import ru.vm5277.common.lexer.SourcePosition;
import ru.vm5277.common.StrUtils;
import ru.vm5277.common.cg.CGExcs;
import ru.vm5277.common.cg.CodeGenerator;
import ru.vm5277.common.cg.scopes.CGCellsScope;
import ru.vm5277.common.cg.scopes.CGMethodScope;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.cg.scopes.CGVarScope;
import ru.vm5277.common.VarType;
import ru.vm5277.common.cg.CGCells;
import ru.vm5277.common.cg.DataSymbol;
import ru.vm5277.common.cg.scopes.CGClassScope;
import ru.vm5277.common.enums.CodegenResult;
import ru.vm5277.common.enums.J8BException;
import ru.vm5277.common.enums.RtosFeature;
import ru.vm5277.common.enums.StrictLevel;
import ru.vm5277.common.exceptions.CompileException;
import ru.vm5277.compiler.Instance;
import static ru.vm5277.compiler.Main.debugAST;
import ru.vm5277.compiler.nodes.AstNode;
import ru.vm5277.compiler.nodes.ClassNode;
import ru.vm5277.compiler.nodes.MethodNode;
import ru.vm5277.compiler.nodes.ObjectTypeNode;
import ru.vm5277.compiler.nodes.TokenBuffer;
import ru.vm5277.compiler.nodes.expressions.bin.BinaryExpression;
import ru.vm5277.compiler.semantic.AstHolder;
import ru.vm5277.compiler.semantic.CIScope;
import ru.vm5277.compiler.semantic.ClassScope;
import ru.vm5277.compiler.semantic.InterfaceScope;
import ru.vm5277.compiler.semantic.MethodSymbol;
import ru.vm5277.compiler.semantic.Scope;
import ru.vm5277.compiler.semantic.Symbol;

public class NewExpression extends ExpressionNode {
	private	List<String>			path;
	private	List<ExpressionNode>	args;
	private	VarType[]				argTypes;
	private	CIScope					cis;
	private	String					methodName;
	
	public NewExpression(Instance inst, TokenBuffer tb, SourcePosition sp, List<String> path) throws CompileException {
		super(inst, tb, sp);
		
		this.path = path;
		this.args = parseArguments(tb);
	}

	public NewExpression(Instance inst, TokenBuffer tb, SourcePosition sp, String path, List<ExpressionNode> args) throws CompileException {
		super(inst, tb, sp);
		
		this.path = new ArrayList<>();
		this.path.add(path);
		this.args = args;
	}

	public List<ExpressionNode> getArguments() {
		return args;
	}

	@Override
	public boolean preAnalyze() {
		boolean result = true;
		debugAST(this, PRE, true, getFullInfo());

		if(null==args) {
			markError("Arguments list cannot be null");
			result = false;
		}
		else {
			for(int i=0; i<args.size(); i++) {
				ExpressionNode arg = args.get(i);
				if(null==arg) {
					markError("Argument cannot be null");
					result=false;
				}
				result&=arg.preAnalyze();
			}
		}

		debugAST(this, PRE, false, result, getFullInfo());
		return result;
	}

	@Override
	public boolean declare(Scope scope) {
		boolean result = true;
		debugAST(this, DECLARE, true, getFullInfo());

		for(int i=0; i<args.size(); i++) {
			ExpressionNode arg = args.get(i);
			result&=arg.declare(scope);
		}

		debugAST(this, DECLARE, false, result, getFullInfo());
		return result;
	}

	@Override
	public boolean postAnalyze(Scope scope, CodeGenerator cg, CGScope parent) {
		boolean result = true;
		debugAST(this, POST, true, getFullInfo());
		cgScope = cg.enterExpression(parent, sp, cgScope, toString());

		try {
			//if(1<path.size()) {
				cis = scope.getThis();
				for(int i=0; i<path.size(); i++) {
					cis = cis.resolveCI(null, path.get(i), i!=0, new HashSet<>());
					if(null==cis || cis instanceof InterfaceScope) {
						markError("Unresolved class scope '" + path.get(i) + "' in '" + toString() + "'");
						result = false;
					}
				}
			//}
			methodName = path.get(path.size()-1);
			
/*			if(null!=pathExpr) {
				result&=pathExpr.postAnalyze(scope, cg);

				if(!(pathExpr instanceof TypeReferenceExpression)) {
					markError("TODO Invalid method call expression:" + pathExpr);
					result = false;
				}
				ExpressionNode optimizedParentScope = pathExpr.optimizeWithScope(scope, cg);
				if(null!=optimizedParentScope) {
					pathExpr = optimizedParentScope;
					result&=pathExpr.postAnalyze(scope, cg);
				}
			}
*/

			argTypes = new VarType[args.size()];
			for(int i=0; i<args.size(); i++) {
				ExpressionNode arg = args.get(i);
				result&=arg.postAnalyze(scope, cg, cgScope);
				if(result) {
					// Резолвинг QualifiedPathExpression
					ExpressionNode resolved = resolveQualifiedPathExpr(arg);
					if(null!=resolved) {
						arg = resolved;
						args.set(i, resolved);
					}
					argTypes[i] = arg.getType();
				}
			}
			
			if(result) {
				if(null==cis) {
					symbol = ((ClassScope)scope.getThis()).resolveConstructor(methodName, argTypes, false, new HashSet<>());
				}
				else {
					symbol = ((ClassScope)cis).resolveConstructor(methodName, argTypes, true, new HashSet<>());
				}
				if(null==symbol) {
					markError("Method '" + methodName + "(" + StrUtils.toString(argTypes) + ")' not found");
					result = false;
				}
			}
			
			if(result) {
				type = VarType.fromClassName(symbol.getName());
				symbol.setCGScope(cgScope);
			}
		}
		catch (CompileException e) {
			markError(e.getMessage());
			result = false;
		}

		debugAST(this, POST, false, result, getFullInfo());
		return result;
	}
	
	@Override
	public void codeOptimization(Scope scope, CodeGenerator cg) {
		for(int i=0; i<args.size(); i++) {
			ExpressionNode arg = args.get(i);
			arg.codeOptimization(scope, cg);
			try {
				ExpressionNode optimizedExpr = arg.optimizeWithScope(scope, cg);
				if(null != optimizedExpr) {
					arg = optimizedExpr;
					args.set(i, arg);
				}
			}
			catch(CompileException ex) {
				markError(ex);
			}
		}
	}

	@Override
	public Object codeGen(CodeGenerator cg, boolean toAccum, CGExcs excs) throws CompileException {
		if(cgDone || disabled) return null;
		cgDone = true;

		CIScope cis = (CIScope)((MethodSymbol)symbol).getScope().getParent();
		String classNameStr = cis.getName();

		if(cg.getDevice().isLowRAM() && StrictLevel.NONE!=inst.getStrictLevel()) {
			if(StrictLevel.STRONG==inst.getStrictLevel()) {
				markError("HEAP usage on low memory device " + cg.getDevice().getUniqueName());
			}
			else {
				markWarning("HEAP usage on low memory device " + cg.getDevice().getUniqueName());
			}
		}

		
		int refTypeSize = 1; // TODO Определить значение на базе количества используемых типов класса
		// Всегда сохраняем heapIReg, метод может использовать его в своих целях
		cg.pushHeapReg(cgScope);

		putArgsToStack(cg, cgScope, refTypeSize, excs);
		depCodeGen(cg, excs);

		// Проверяем, нужно ли принудительно генерировать код для методов, имеющих аннотацию @EntryPoint
		if(null!=symbol && symbol instanceof MethodSymbol) {
			MethodNode methodNode = (MethodNode)((MethodSymbol)symbol).getNode();

			// Получаем класс создаваемого экземпляра 
			ObjectTypeNode objTypeNode = methodNode.getObjTypeNode();
			if(null!=objTypeNode && objTypeNode instanceof ClassNode) {
				ClassNode classNode = (ClassNode)objTypeNode;
				CGClassScope cgClassScope = ((CGClassScope)classNode.getCGScope());
				if(null!=cgClassScope) {
					// Перебираем интерфейсы, указанные в объявлении класса (implements)
					for(ImplementInfo imlementInfo : cgClassScope.getImlementInfos()) {
						if(imlementInfo.getType().isClassType()) {
							// Разрешаем интерфейс
							CIScope resolveCI = classNode.getScope().resolveCI(null, imlementInfo.getType().getClassName(), false, new HashSet<>());
							// Проверяем, что это интерфейс с runtime-путём (загружен из runtime директории)
							if(resolveCI instanceof InterfaceScope && null!=((InterfaceScope)resolveCI).getRuntimePath()) {
								InterfaceScope iScope = ((InterfaceScope)resolveCI);
// Сверяем путь интерфейса и сигнатуры методов со списком persist
								for(MethodSymbol inerfaceMethodSymbol : iScope.getMethods()) {
									if(inerfaceMethodSymbol.isEntryPoint()) {
										for(AstNode node : classNode.getBody().getChildren()) {
											if(node instanceof MethodNode) {
												MethodNode _methodNode = (MethodNode)node;
												CGMethodScope _cgMethodScope = (CGMethodScope)_methodNode.getCGScope();
												if(null!=_cgMethodScope && _cgMethodScope.getSignature().equals(inerfaceMethodSymbol.getSignature())) {
													// Нашли нужный метод — принудительно генерируем код
													_methodNode.codeGen(cg, false, new CGExcs());
													break;
												}
											}
										}
									}
								}
							}
						}
					}
				}
			}
		}

/*		
		
		// Проверяем, нужно ли принудительно генерировать код для методов, указанных в persist (методы, которые не должны быть исключены оптимизатором)
		if(!persists.isEmpty() && null!=symbol && symbol instanceof MethodSymbol) {
			MethodNode methodNode = (MethodNode)((MethodSymbol)symbol).getNode();
			
			// Получаем класс создаваемого экземпляра 
			ObjectTypeNode objTypeNode = methodNode.getObjTypeNode();
			if(null!=objTypeNode && objTypeNode instanceof ClassNode) {
				ClassNode classNode = (ClassNode)objTypeNode;
				CGClassScope cgClassScope = ((CGClassScope)classNode.getCGScope());
				if(null!=cgClassScope) {
					// Перебираем интерфейсы, указанные в объявлении класса (implements)
					for(ImplementInfo imlementInfo : cgClassScope.getImlementInfos()) {
						if(imlementInfo.getType().isClassType()) {
							// Разрешаем интерфейс
							CIScope resolveCI = classNode.getScope().resolveCI(null, imlementInfo.getType().getClassName(), false);
							// Проверяем, что это интерфейс с runtime-путём (загружен из runtime директории)
							if(resolveCI instanceof InterfaceScope && null!=((InterfaceScope)resolveCI).getRuntimePath()) {
								InterfaceScope iScope = ((InterfaceScope)resolveCI);
// Сверяем путь интерфейса и сигнатуры методов со списком persist
								for(String signature : imlementInfo.getSignatures()) {
									if(persists.contains(iScope.getRuntimePath() + "." + iScope.getName() + "." + signature)) {
										// Нашли метод в persist — ищем его реализацию в классе
										for(AstNode node : classNode.getBody().getChildren()) {
											if(node instanceof MethodNode) {
												MethodNode _methodNode = (MethodNode)node;
												CGMethodScope _cgMethodScope = (CGMethodScope)_methodNode.getCGScope();
												if(null!=_cgMethodScope && _cgMethodScope.getSignature().equals(signature)) {
													// Нашли нужный метод — принудительно генерируем код
													_methodNode.codeGen(cg, false, new CGExcs());
													//TODO перенесено в отстройку самого метода.
													//((CGMethodScope)_methodNode.getCGScope()).getLabel().setPersist();
												}
											}
										}
									}
								}
							}
						}
					}
				}
			}
		}
*/
		CGMethodScope mScope = (CGMethodScope)((AstHolder)symbol).getNode().getCGScope().getScope(CGMethodScope.class);
		cg.invokeConstr(cgScope, mScope.getStartLabel());
		
		releaseVars(cg);
		return CodegenResult.RESULT_IN_ACCUM;
	}

	private void putArgsToStack(CodeGenerator cg, CGScope cgs, int refTypeSize, CGExcs excs) throws CompileException {
		if(!args.isEmpty()) {

			//CGMethodScope mScope = (CGMethodScope)symbol.getCGScope(CGMethodScope.class);
			CGMethodScope mScope = (CGMethodScope)((AstHolder)symbol).getNode().getCGScope().getScope(CGMethodScope.class);
			mScope.clearArgs(); //скорее всего не зайдет, нам нужно удалять только те, которые мы даобавили

			//CGIContainer cont = new CGIContainer();
			for(int i=0; i<args.size(); i++) {
			//for(int i=args.size()-1; i>=0; i--) {
				// Получаем параметр вызываемого метода
				Symbol paramSymbol = ((MethodSymbol)symbol).getParameters().get(i);
				VarType paramVarType = paramSymbol.getType();

				// Получаем выражение передаваемое этому параметру
				ExpressionNode argExpr = args.get(i);
				// Получаю из scope вызываемого метода переменую с именем параметра(пустая переменная уже создана, или создан Alias)
				Symbol vSymbol = ((MethodSymbol)symbol).getScope().resolveVar(paramSymbol.getName());
//				int exprTypeSize = paramVarType.getSize(); //argTypes[i].getSize(); - не верно, потому что тип переменной может быть меньшего размера 
//				if(-1 == exprTypeSize) exprTypeSize = cg.getRefSize();
				// Создаем новую область видимости переменной в вызываемом методе
				// Зачем суммирую с refTypeSize? int varSize = paramVarType.isArray() || paramVarType.isClassType() ? refTypeSize + cg.getRefSize() : exprTypeSize;
				int varSize = paramVarType.isReferenceType() ? cg.getRefSize() : paramVarType.getSize();

				//CGVarScope dstVScope = cg.enterLocal(symbol.getCGScope(CGMethodScope.class), null, vSymbol.getType(), varSize, false, vSymbol.getName());
				CGVarScope dstVScope = cg.enterLocal(mScope, null, vSymbol.getType(), varSize, false, vSymbol.getName());
				dstVScope.build(null); // Выделяем память в стеке

				vSymbol.setCGScope(dstVScope);

				if(argExpr instanceof LiteralExpression) {
					// Выполняем зависимость
					argExpr.codeGen(cg, false, excs);
					LiteralExpression le = (LiteralExpression)argExpr;
					if(VarType.CSTR!=argExpr.getType()) {
						cg.pushConst(cgs, varSize, le.getType().isFixedPoint() ? le.getFixedValue() : le.getNumValue(), le.getType().isFixedPoint());
					}
					else {
						cg.pushCells(cgs, 0, new CGCells(cg.defineData(CGScope.genId(), -1, le.getStringValue())));
					}
				}
				else if(argExpr instanceof VarFieldExpression) {
					argExpr.codeGen(cg, false, excs);
					cg.pushCells(cgs, varSize, argExpr.getCells());
				}
				else if(argExpr instanceof MethodCallExpression) {
					argExpr.codeGen(cg, true, excs);
					cg.pushAccLE(cgs, paramVarType.getSize());
				}
				else if(argExpr instanceof BinaryExpression) {
					argExpr.codeGen(cg, true, excs);
					cg.pushAccLE(cgs, paramVarType.getSize());
				}
				else if(argExpr instanceof EnumExpression) {
					cg.pushConst(cgs, 0x01, ((EnumExpression)argExpr).getIndex(), false);
				}
				else if(argExpr instanceof NewExpression) {
					argExpr.codeGen(cg, true, excs);
					cg.pushAccLE(cgs, cg.getRefSize());
				}
				else if(argExpr instanceof NewArrayExpression) {
					argExpr.codeGen(cg, true, excs);
					cg.pushAccLE(cgs, cg.getRefSize());
				}
				else {
					throw new CompileException("Unsupported expression:" + argExpr);
				}
			}
		}
	}

	@Override
	public List<AstNode> getChildren() {
		return null;
	}

	@Override
	public String toString() {
		return "new " + StrUtils.toString(path) + "(" + StrUtils.toString(argTypes) + ")";
	}
	
	public String getFullInfo() {
		return getClass().getSimpleName() + " " + toString();
	}
}
