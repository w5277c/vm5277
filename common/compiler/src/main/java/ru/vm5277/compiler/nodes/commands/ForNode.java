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

package ru.vm5277.compiler.nodes.commands;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.DECLARE;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.POST;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.PRE;
import ru.vm5277.common.cg.CodeGenerator;
import ru.vm5277.common.cg.scopes.CGBlockScope;
import ru.vm5277.common.cg.CGBranch;
import ru.vm5277.common.cg.CGExcs;
import ru.vm5277.common.cg.scopes.CGLoopBlockScope;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.enums.CodegenResult;
import ru.vm5277.compiler.nodes.AstNode;
import ru.vm5277.compiler.nodes.BlockNode;
import ru.vm5277.compiler.nodes.TokenBuffer;
import ru.vm5277.compiler.nodes.VarNode;
import ru.vm5277.compiler.nodes.expressions.ExpressionNode;
import ru.vm5277.common.lexer.Delimiter;
import ru.vm5277.common.lexer.J8BKeyword;
import ru.vm5277.common.lexer.TokenType;
import ru.vm5277.common.VarType;
import ru.vm5277.common.exceptions.CompileException;
import ru.vm5277.compiler.Instance;
import static ru.vm5277.compiler.Main.debugAST;
import ru.vm5277.compiler.nodes.expressions.LiteralExpression;
import ru.vm5277.compiler.semantic.BlockScope;
import ru.vm5277.compiler.semantic.Scope;

public class ForNode extends CommandNode {
    private	AstNode			init;
    private	ExpressionNode	condition;
    private	ExpressionNode	iteration;
    private	BlockNode		blockNode;
	private	BlockNode		elseBlockNode;
	private	BlockScope		forScope;
	private	BlockScope		bodyScope;
	private	BlockScope		elseScope;
	private	CGScope			jumpNext;
	private	CGBranch		branch;
	private	boolean			alwaysTrue;
	private	boolean			alwaysFalse;
	
    public ForNode(Instance inst, TokenBuffer tb) {
        super(inst, tb);
        
        consumeToken(tb); // Потребляем "for"
        try {consumeToken(tb, Delimiter.LEFT_PAREN);} catch(CompileException e) {markFirstError(e);}
        
        // Инициализация
        if(!tb.match(Delimiter.SEMICOLON)) {
			try {
				VarType type = checkPrimtiveType();
				if(null == type) type = checkClassType();
				List<ExpressionNode> arrDimensions = null;
				if(null != type) arrDimensions = parseArrayDimensions(); //TODO
				if(null != arrDimensions) {
					for(int i=0; i<arrDimensions.size(); i++) type = VarType.arrayOf(type);
				}
				if(null != type) {
					String name = null;
					try {name = consumeToken(tb, TokenType.IDENTIFIER).getStringValue();} catch(CompileException e) {markFirstError(e);}
					this.init = new VarNode(inst, tb, null, new HashSet<>(), type, name);
				}
				else {
					this.init = new ExpressionNode(inst, tb).parse();
					try {consumeToken(tb, Delimiter.SEMICOLON);} catch(CompileException e) {markFirstError(e);}
				}
			}
			catch(CompileException e) {
				markFirstError(e);
			}
		}
		else {
			this.init = null;
			try {
				consumeToken(tb, Delimiter.SEMICOLON);
			}
			catch(CompileException e) {
				markFirstError(e);
			}
		}
        
        // Условие
        try {
			this.condition = (tb.match(Delimiter.SEMICOLON) ? null : new ExpressionNode(inst, tb).parse());
		}
		catch(CompileException e) {
			markFirstError(e);
		}
        try {
			consumeToken(tb, Delimiter.SEMICOLON);
		}
		catch(CompileException e) {
			markFirstError(e);
		}
        
        // Итерация
        try {
			this.iteration = (tb.match(Delimiter.RIGHT_PAREN) ? null : new ExpressionNode(inst, tb).parse());
		}
		catch(CompileException e) {
			markFirstError(e);
		}
        
		try {
			consumeToken(tb, Delimiter.RIGHT_PAREN);
		}
		catch(CompileException e) {
			markFirstError(e);
		}
		
        // Основной блок
		try {
			blockNode = (tb.match(Delimiter.LEFT_BRACE) ? new BlockNode(inst, tb, "body") : new BlockNode(inst, tb, parseStatement(inst), "body"));
		}
		catch(CompileException e) {
			markFirstError(e);
		}
       
        // Блок else (если есть)
        if(tb.match(J8BKeyword.ELSE)) {
			consumeToken(tb);
			try {
				elseBlockNode = (tb.match(Delimiter.LEFT_BRACE) ? new BlockNode(inst, tb, "else") : new BlockNode(inst, tb, parseStatement(inst), "else"));
			}
			catch(CompileException e) {
				markFirstError(e);
			}
        }
    }
    
    // Геттеры
    public AstNode getInitialization() {
        return init;
    }
    
    public ExpressionNode getCondition() {
        return condition;
    }
    
    public ExpressionNode getIteration() {
        return iteration;
    }
    
	public boolean isAlwaysFalse() {
		return alwaysFalse;
	}
	
    public BlockNode getBody() {
        return blockNode;
    }
    
    public BlockNode getElseBlock() {
        return elseBlockNode;
    }
    
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("for (");
        sb.append(init != null ? init : ";");
        sb.append(condition != null ? condition : ";");
        sb.append(iteration != null ? iteration : "");
        sb.append(") ");
        sb.append(blockNode);
        
        if(null!=elseBlockNode) {
            sb.append(" else ").append(elseBlockNode);
        }
        
        return sb.toString();
    }
	
	public String getFullInfo() {
		return toString();
	}

	@Override
	public boolean preAnalyze() {
		boolean result = true;
		debugAST(this, PRE, true, getFullInfo());

		// Проверка блока инициализации
		if(null!=init) {
			result&=init.preAnalyze();
		}

		// Проверка условия цикла
		if(null!=condition) {
			result&=condition.preAnalyze();
		}

		// Проверка блока итерации
		if(null!=iteration) {
			result&=iteration.preAnalyze();
		}

		// Проверка основного тела цикла
		if(null!=blockNode) {
			result&=blockNode.preAnalyze();
		}

		// Проверка else-блока (если есть)
		if(null!=elseBlockNode) {
			result&=elseBlockNode.preAnalyze();
		}
		
		debugAST(this, PRE, false, result, getFullInfo());
		return result;
	}

	@Override
	public boolean declare(Scope scope) {
		boolean result = true;
		debugAST(this, DECLARE, true, getFullInfo());
		
		// Создаем новую область видимости для всего цикла
		forScope = new BlockScope(scope, false);

		// Объявление блока инициализации
		if(null!=init) {
			result&=init.declare(forScope);
		}

		// Объявление условия
		if(null!=condition) {
			result&=condition.declare(forScope);
		}

		// Объявление блока итерации
		if(null!=iteration) {
			result&=iteration.declare(forScope);
		}

		// Объявление тела цикла
		if(null!=blockNode) {
			bodyScope = new BlockScope(forScope, true);
			result&=blockNode.declare(bodyScope);
		}
		
		// Объявление else-блока (если есть)
		if(null!=elseBlockNode) {
			elseScope = new BlockScope(forScope, false);
			result&=elseBlockNode.declare(elseScope);
		}
		
		debugAST(this, DECLARE, false, result, getFullInfo() + (declarationPendingNodes.containsKey(this) ? " [DP]" : ""));
		return result;
	}

	@Override
	public boolean postAnalyze(Scope scope, CodeGenerator cg, CGScope parent) {
		boolean result = true;
		debugAST(this, POST, true, getFullInfo());
		cgScope = cg.enterLoopBlock(parent, sp, "for");
		
		// Для метка на next блок используется для ForNode 
		((CGLoopBlockScope)cgScope).getNextLbScope().setUsed();
		// Анализ блока инициализации
		if(null!=init) {
			result&=init.postAnalyze(forScope, cg, cgScope);
			if(result) {
				// Резолвинг QualifiedPathExpression
				ExpressionNode resolved = resolveQualifiedPathExpr(init);
				if(null!=resolved) {
					init = resolved;
				}
			}
		}
		// Помещаем метку начала итерации
		cgScope.append(((CGLoopBlockScope)cgScope).getStartLbScope());
		// Проверка типа условия
		if(condition!=null) {
			result&=condition.postAnalyze(forScope, cg, cgScope);
			if(result) {
				if(result) {
					// Резолвинг QualifiedPathExpression
					ExpressionNode resolved = resolveQualifiedPathExpr(condition);
					if(null!=resolved) {
						condition = resolved;
					}
				}
			}
			
			if(result) {
				VarType condType = condition.getType();
				if(null==condType || VarType.BOOLEAN!=condType) {
					markError("Loop condition must be boolean, got: " + condType);
					result = false;
				}
			}
			
			if(result && condition instanceof LiteralExpression) {
				if(((LiteralExpression)condition).getBooleanValue()) {
					alwaysTrue = true;
				}
				else {
					alwaysFalse = true;
				}
			}
		}

		// Анализ тела цикла
		if(null!=blockNode) {
			blockNode.postAnalyze(bodyScope, cg, cgScope);
		}
		
		// Помещаем метку на блок управления переменной
		cgScope.append(((CGLoopBlockScope)cgScope).getNextLbScope());

		// Анализ блока итерации
		if(null!=iteration) {
			result&=iteration.postAnalyze(forScope, cg, cgScope);
			if(result) {
				// Резолвинг QualifiedPathExpression
				ExpressionNode resolved = resolveQualifiedPathExpr(iteration);
				if(null!=resolved) {
					iteration = resolved;
				}
			}
		}
		// Помещаем блок для будущей генерации jump на новую итерацию
		//TODO нужно отказаться от jumpNext
		jumpNext = new CGScope(); //postAnalyze может вызываться множество раз и каждый раз будет добавляться в новый scope
		cgScope.append(jumpNext);
		// Помещаем метку else блока
		cgScope.append(((CGLoopBlockScope)cgScope).getElseLbScope());
		// Анализ else-блока
		if(null!=elseBlockNode) {
			elseBlockNode.postAnalyze(elseScope, cg, cgScope);
		}
		
		// Проверяем бесконечный цикл с возвратом
		if(condition instanceof LiteralExpression && Boolean.TRUE.equals(((LiteralExpression)condition).getValue()) && isControlFlowInterrupted(blockNode)) {
			markWarning("Code after infinite while loop is unreachable");
		}

		// Помещаем метку конца цикла
		cgScope.append(((CGLoopBlockScope)cgScope).getEndLbScope());

		branch = new CGBranch(((CGLoopBlockScope)cgScope).getElseLbScope());
		
		debugAST(this, POST, false, result, getFullInfo());
		return result;
	}

	@Override
	public void codeOptimization(Scope scope, CodeGenerator cg) {
		if(null!=init) {
			init.codeOptimization(scope, cg);
			if(init instanceof ExpressionNode) {
				try {
					ExpressionNode optimizedExpr = ((ExpressionNode)init).optimizeWithScope(scope, cg);
					if(null!=optimizedExpr) {
						init = optimizedExpr;
					}
				}
				catch(CompileException ex) {
					markError(ex);
				}
			}
		}
		
		if(null!=condition) {
			condition.codeOptimization(scope, cg);
			try {
				ExpressionNode optimizedExpr = condition.optimizeWithScope(scope, cg);
				if(null != optimizedExpr) {
					condition = optimizedExpr;
				}
			}
			catch(CompileException ex) {
				markError(ex);
			}
		}
		
		if(null!=iteration) {
			iteration.codeOptimization(scope, cg);
			try {
				ExpressionNode optimizedExpr = iteration.optimizeWithScope(scope, cg);
				if(null != optimizedExpr) {
					iteration = optimizedExpr;
				}
			}
			catch(CompileException ex) {
				markError(ex);
			}
		}

		if(null!=blockNode) {
			blockNode.codeOptimization(scope, cg);
		}
		
		if(null!=elseBlockNode) {
			elseBlockNode.codeOptimization(scope, cg);
		}

		if(null!=condition && condition instanceof LiteralExpression) {
			LiteralExpression le = (LiteralExpression)condition;
			if(VarType.BOOLEAN==le.getType()) {
				if((boolean)le.getValue()) {
					alwaysTrue = true;
				}
				else {
					alwaysFalse = true;
				}
			}
		}
	}

	@Override
	public List<AstNode> getChildren() {
		if(null==elseBlockNode) {
			return Arrays.asList(blockNode);
		}
		return Arrays.asList(blockNode, elseBlockNode);
	}
	
	@Override
	public Object codeGen(CodeGenerator cg, boolean toAccum, CGExcs excs) throws CompileException {
		if(cgDone || disabled) return null;
		cgDone = true;
		
		CodegenResult result = null;
		
		if(!alwaysFalse) {
			if(null!=condition) {
				condition.getCGScope().setBranch(branch);
			}

			if(null!=init) {
				if(init instanceof VarNode) {
					((VarNode)init).codeGen(cg, false, forScope, excs);
				}
				else {
					init.codeGen(cg, false, excs);
				}
			}
//TODO См. в IfNode, необходима проверка на результат condition.codeGen	
			if(null!=condition && !alwaysTrue) {
				Object obj = condition.codeGen(cg, false, excs);
//TODO				if(obj==CodegenResult.TRUE) {
//					return trueExpr.codeGen(cg, toAccum, excs);
//				}
//				else if(obj==CodegenResult.FALSE) {
//					return falseExpr.codeGen(cg, toAccum, excs);
//				}
//				else
				if(obj==CodegenResult.RESULT_IN_ACCUM) {
					cg.boolAccCond(cgScope, branch, true);
				}
				else if(obj==CodegenResult.RESULT_IN_FLAG) {
					cg.boolFlagCond(cgScope, false, branch);
				}
				else if(obj==CodegenResult.RESULT_IN_INV_FLAG) {
					cg.boolFlagCond(cgScope, true, branch);
				}
			}

			if(null!=blockNode) {
				blockNode.codeGen(cg, false, excs);
			}

			if(null!=iteration) {
				iteration.codeGen(cg, false, excs);
			}

			cg.jump(jumpNext, ((CGLoopBlockScope)cgScope).getStartLbScope());
		}
		
		if(null!=elseBlockNode) {
			elseBlockNode.codeGen(cg, false, excs);
		}
		
		((CGBlockScope)cgScope).build(cg, false, excs);

		releaseVars(cg);
		return result;
	}
}