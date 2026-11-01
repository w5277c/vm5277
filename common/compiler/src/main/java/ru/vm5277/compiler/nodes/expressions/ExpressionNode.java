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

import ru.vm5277.compiler.nodes.expressions.bin.BinaryExpression;
import java.util.ArrayList;
import java.util.List;
import ru.vm5277.common.NumUtils;
import ru.vm5277.common.lexer.Delimiter;
import ru.vm5277.common.lexer.J8BKeyword;
import ru.vm5277.common.lexer.Operator;
import static ru.vm5277.common.lexer.Operator.MINUS;
import static ru.vm5277.common.lexer.Operator.PLUS;
import ru.vm5277.common.enums.Property;
import static ru.vm5277.common.enums.SemanticAnalyzePhase.DECLARE;
import ru.vm5277.common.lexer.SourcePosition;
import ru.vm5277.common.cg.CGExcs;
import ru.vm5277.common.cg.CodeGenerator;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.lexer.TokenType;
import ru.vm5277.common.VarType;
import ru.vm5277.common.cg.CGCells;
import ru.vm5277.common.cg.scopes.CGCellsScope;
import ru.vm5277.common.enums.OptimizationType;
import ru.vm5277.common.exceptions.CompileException;
import static ru.vm5277.compiler.Main.debugAST;
import ru.vm5277.compiler.nodes.AstNode;
import ru.vm5277.compiler.nodes.FieldNode;
import ru.vm5277.compiler.nodes.TokenBuffer;
import ru.vm5277.compiler.nodes.VarNode;
import ru.vm5277.compiler.nodes.expressions.bin.ComparisonExpression;
import ru.vm5277.compiler.semantic.AstHolder;
import ru.vm5277.compiler.semantic.EnumScope;
import ru.vm5277.compiler.semantic.ExceptionScope;
import ru.vm5277.compiler.semantic.Scope;
import ru.vm5277.compiler.semantic.Symbol;
import ru.vm5277.compiler.semantic.VarSymbol;
import ru.vm5277.common.lexer.tokens.Token;
import ru.vm5277.compiler.Instance;
import ru.vm5277.compiler.semantic.InitNodeHolder;

public class ExpressionNode extends AstNode {
	private		static	final	double	CMP_TOLERANCE = 0.0001;
	protected					VarType type;
	
	public ExpressionNode(Instance inst, TokenBuffer tb) {
		super(inst, tb);
	}
	
	public ExpressionNode(Instance inst, TokenBuffer tb, SourcePosition sp) {
		super(inst, tb, sp);
	}

	public ExpressionNode parse() throws CompileException {
        return parseAssignment();
    }
   
	private ExpressionNode parseAssignment() throws CompileException {
		ExpressionNode left = parseBinary(0);

		if (tb.match(TokenType.OPERATOR) && ((Operator)tb.current().getValue()).isAssignment()) {
			Operator operator = ((Operator)consumeToken(tb).getValue());
			ExpressionNode right = parseAssignment();

			return optimizeExpression(BinaryExpression.create(inst, tb, tb.getSP(), left, operator, right));
		}

		return optimizeExpression(left);
	}
	
	
	private ExpressionNode parseBinary(int minPrecedence) throws CompileException {
        ExpressionNode left = parseUnary();

		while(tb.match(TokenType.OPERATOR)) {
            Operator operator = ((Operator)tb.current().getValue());

			if(operator==Operator.TERNARY) {
				if(minPrecedence>Operator.PRECEDENCE.get(operator)) {
					break;
				}
				consumeToken(tb);

				ExpressionNode trueExpr = parseBinary(Operator.PRECEDENCE.get(operator));
				consumeToken(tb, Delimiter.COLON);
				ExpressionNode falseExpr = parseBinary(Operator.PRECEDENCE.get(operator));
				if(left instanceof LiteralExpression) {
					Object val = ((LiteralExpression)left).getValue();
					if(val instanceof Boolean) {
						return (Boolean)val ? trueExpr : falseExpr;
					}
				}
				return new TernaryExpression(inst, tb, sp, left, trueExpr, falseExpr);
			}

			if(operator==Operator.INSTANCEOF || operator==Operator.IS) {
				consumeToken(tb); // Пропускаем 'is'

				// Запрещаем литералы слева
				if(left instanceof LiteralExpression) {
					throw new CompileException("Literals cannot be used with 'instanceof'", left.getSP());
				}

				if(minPrecedence>Operator.PRECEDENCE.get(operator)) {
					break;
				}
				
				ExpressionNode typeExpr = null;
				if(tb.match(TokenType.TYPE)) {
					VarType type = checkPrimtiveType();
					if(null == type) type = checkClassType();
					if(null != type) type = checkArrayType(type);
					typeExpr = new LiteralExpression(inst, tb, sp, type);
				}
				else {
					typeExpr = parseTypeReference(); // Разбираем выражение типа
				}
				String varName = null;
				if(tb.match(J8BKeyword.AS)) {
					tb.consume(); // Потребляем "as"
					// Проверяем, что после типа идет идентификатор
					if(tb.match(TokenType.IDENTIFIER)) {
						varName = consumeToken(tb).getStringValue();
					}
					else {
						markError("TODO Expected variable name after type in pattern matching");
					}
				}
				return optimizeExpression(new InstanceOfExpression(inst, tb, left, typeExpr, varName));
			}
			
			Integer precedence = Operator.PRECEDENCE.get(operator);
            if(precedence == null || precedence<minPrecedence) {
				break;
			}
            consumeToken(tb);
			
			ExpressionNode right = parseBinary(precedence + (operator.isAssignment() ? 0 : 1));
			ExpressionNode optimizedNode = optimizeOperationChain(left, operator, right);
			if(null!=optimizedNode) {
				left = optimizedNode;
			}
			else {
				left = BinaryExpression.create(inst, tb, sp, left, operator, right);
			}
		}
        return left;
    }
	
	// Агрессивная оптимизация
	private ExpressionNode optimizeOperationChain(ExpressionNode left, Operator op, ExpressionNode right) throws CompileException {
		boolean modified = false;
		// Оптимизация унарных операций (если левая часть - унарный оператор)
		if (right instanceof UnaryExpression) {
			UnaryExpression unary = (UnaryExpression)right;
			ExpressionNode optimized = optimizeUnary(unary);
			if(null!=optimized) {
				right = optimized;
				modified = true;
			}
		}
		
		if (left instanceof LiteralExpression && right instanceof LiteralExpression) {
			Object leftVal = ((LiteralExpression)left).getValue();
			Object rightVal = ((LiteralExpression)right).getValue();

			if ((op.isLogical() || op.isComparison()) && leftVal instanceof Boolean && rightVal instanceof Boolean) {
				switch(op) {
					case AND:	return new LiteralExpression(inst, tb, left.getSP(), ((Boolean)leftVal) && ((Boolean)rightVal));
					case OR:	return new LiteralExpression(inst, tb, left.getSP(), ((Boolean)leftVal) || ((Boolean)rightVal));
					case EQ:	return new LiteralExpression(inst, tb, left.getSP(), ((Boolean)leftVal) == ((Boolean)rightVal));
					case NEQ:	return new LiteralExpression(inst, tb, left.getSP(), ((Boolean)leftVal) != ((Boolean)rightVal));
					default:	return BinaryExpression.create(	inst, tb, left.getSP(), new LiteralExpression(inst, tb, left.getSP(), left), op,
																new LiteralExpression(inst, tb, left.getSP(), right));
				}
			}
			else if (op.isComparison() && leftVal instanceof Number && rightVal instanceof Number) {
				double delta = ((Number)leftVal).doubleValue() - ((Number)rightVal).doubleValue();
				switch(op) {
					case EQ:	return new LiteralExpression(inst, tb, left.getSP(), Math.abs(delta) < CMP_TOLERANCE);
					case NEQ:	return new LiteralExpression(inst, tb, left.getSP(), Math.abs(delta) >= CMP_TOLERANCE);
					case LT:	return new LiteralExpression(inst, tb, left.getSP(), 0d > delta);
					case GT:	return new LiteralExpression(inst, tb, left.getSP(), 0d < delta);
					case LTE:	return new LiteralExpression(inst, tb, left.getSP(), 0d >= delta);
					case GTE:	return new LiteralExpression(inst, tb, left.getSP(), 0d <= delta);
					default: throw parserError("Invalid comparision operator: " + op);
				}
			}
		}
		else if(Operator.AND == op &&
				left instanceof LiteralExpression && ((LiteralExpression)left).isBoolean() && 1==((LiteralExpression)left).getNumValue()) {
			return right;
		}
		else if(Operator.AND == op &&
				right instanceof LiteralExpression && ((LiteralExpression)right).isBoolean() && 1==((LiteralExpression)right).getNumValue()) {
			return left;
		}

		
		if(op.isAssignment()) {
			if(right instanceof BinaryExpression) {
				BinaryExpression bRight = (BinaryExpression)right;
				if (left instanceof VarFieldExpression && (Operator.PLUS==bRight.getOperator() || Operator.MINUS==bRight.getOperator())) {
					if(	(bRight.getLeft() instanceof VarFieldExpression && bRight.getRight() instanceof LiteralExpression) ||
						(bRight.getLeft() instanceof LiteralExpression && bRight.getRight() instanceof VarFieldExpression)) {

						VarFieldExpression ve = (VarFieldExpression)(bRight.getLeft() instanceof VarFieldExpression ? bRight.getLeft() : bRight.getRight());
						LiteralExpression le = (LiteralExpression)(bRight.getLeft() instanceof VarFieldExpression ? bRight.getRight(): bRight.getLeft());
						if(	ve.getName().equals(((VarFieldExpression)left).getName()) && le.getType().isInteger()) {
							long num = le.getNumValue();
							if(-1 == num || 1 == num) {
								return new UnaryExpression(inst, tb, left.getSP(),
															(Operator.PLUS==bRight.getOperator()^(-1==num)) ? Operator.PRE_INC : Operator.PRE_DEC, left);
							}					
						}
					}
				}
			}
			else if(left instanceof VarFieldExpression && right instanceof VarFieldExpression) {
				if(left.getSymbol()==right.getSymbol()) {
					return new EmptyExpression(inst, tb);
				}
			}
		}
		
		switch(op) {
			case PLUS:
			case MINUS:
				return optimizeAdditiveChain(left, op, right);
			case MULT:
			case DIV:
			case MOD:
				return optimizeMultiplicativeChain(left, op, right);
			case BIT_OR:
			case BIT_AND:
			case BIT_XOR:
				return optimizeBitwiseChain(left, op, right);
			case SHL:
			case SHR:
				ExpressionNode result = optimizeBitwiseChain(left, op, right);
				if(null!=result) return result;
		}
		
		if(modified) {
			return BinaryExpression.create(inst, tb, sp, left, op, right);
		}
		return null;
	}

	private ExpressionNode optimizeAdditiveChain(ExpressionNode left, Operator op, ExpressionNode right) throws CompileException {
		if(Operator.PLUS==op) {
			if(left instanceof CstrConcatExpression) {
				((CstrConcatExpression)left).add(right);
				return left;
			}

			if(	(left instanceof LiteralExpression && ((LiteralExpression)left).getType().isText()) ||
				(right instanceof LiteralExpression && ((LiteralExpression)right).getType().isText())) {
				
				if(!(left instanceof LiteralExpression) || !((LiteralExpression)left).isOverflow()) {
					if(!(right instanceof LiteralExpression) || !((LiteralExpression)right).isOverflow()) {
						return optimizeStringConcat(left, right);
					}
				}
			}
		}
		
		if(left instanceof LiteralExpression && right instanceof LiteralExpression) {
			LiteralExpression lle = (LiteralExpression)left;
			LiteralExpression rle = (LiteralExpression)right;
			Object leftVal = lle.getValue();
			Object rightVal = rle.getValue();

			if (leftVal instanceof Number && rightVal instanceof Number) {
				if (leftVal instanceof Double || rightVal instanceof Double) {
					double a = ((Number)leftVal).doubleValue();
					double b = ((Number)rightVal).doubleValue();
					double result = op == Operator.PLUS ? a + b : a - b;
					return new LiteralExpression(inst, tb, left.getSP(), result);
				}
				else {
					long a = ((Number)leftVal).longValue();
					long b = ((Number)rightVal).longValue();
					long result = op == Operator.PLUS ? a + b : a - b;
					return new LiteralExpression(inst, tb, left.getSP(), result);
				}
			}
		}

		// Собираем все термы additive цепочки
		List<ExpressionNode> positiveTerms = new ArrayList<>();   // Положительные слагаемые
		List<ExpressionNode> negativeTerms = new ArrayList<>();   // Отрицательные слагаемые
		// Собираем термы из левой части
		collectAdditiveTerms(left, positiveTerms, negativeTerms);
		
		// Добавляем правую часть в соответствующую группу
		if(op==Operator.PLUS) positiveTerms.add(right);
		else negativeTerms.add(right);
		

		// Разделяем на константы и переменные
		double totalConstant = 0.0;
		List<ExpressionNode> varPositiveTerms = new ArrayList<>();
		List<ExpressionNode> varNegativeTerms = new ArrayList<>();
		
		// Обрабатываем положительные слагаемые
		for(ExpressionNode term : positiveTerms) {
			if(term instanceof LiteralExpression && ((LiteralExpression)term).getValue() instanceof Number) {
				Number num = (Number)((LiteralExpression)term).getValue();
				totalConstant += num.doubleValue();
			}
			else {
				varPositiveTerms.add(term);
			}
		}
		
		// Обрабатываем отрицательные слагаемые
		for(ExpressionNode term : negativeTerms) {
			if(term instanceof LiteralExpression && ((LiteralExpression)term).getValue() instanceof Number) {
				Number num = (Number)((LiteralExpression)term).getValue();
				totalConstant -= num.doubleValue();
			}
			else {
				varNegativeTerms.add(term);
			}
		}
		
		// Строим результирующее выражение
		ExpressionNode result = null;
		
		// Добавляем положительные переменные слагаемые
		for(ExpressionNode varTerm : varPositiveTerms) {
			if(result == null) {
				result = varTerm;
			}
			else {
				result = BinaryExpression.create(inst, tb, left.getSP(), result, Operator.PLUS, varTerm);
			}
		}
		
		// Добавляем отрицательные переменные слагаемые
		for(ExpressionNode varTerm : varNegativeTerms) {
			if(result == null) {
				result = new UnaryExpression(inst, tb, left.getSP(), Operator.MINUS, varTerm);
			}
			else {
				result = BinaryExpression.create(inst, tb, left.getSP(), result, Operator.MINUS, varTerm);
			}
		}

		// Добавляем константу (если она не равна нулю)
		if(totalConstant != 0.0) {
			ExpressionNode constantNode = createOptimalConstantNode(left.getSP(), totalConstant);
			if(result == null) {
				result = constantNode;
			}
			else if(totalConstant > 0) {
				result = BinaryExpression.create(inst, tb, left.getSP(), result, Operator.PLUS, constantNode);
			}
			else {
				// Для отрицательных констант используем вычитание положительного значения
				result = BinaryExpression.create(inst, tb, left.getSP(), result, Operator.MINUS, createOptimalConstantNode(left.getSP(), -totalConstant));
			}
		}

		if(null!=result) {
			// Проверяем на эквивалентность выражению на входе
			if(result instanceof BinaryExpression) {
				BinaryExpression be = (BinaryExpression)result;
				if(be.getOperator()==op && be.getLeft().equals(left) && be.getRight().equals(right)) {
					return null;
				}
				if(Operator.PLUS==op && be.getOperator()==op && be.getLeft().equals(right) && be.getRight().equals(left)) {
					return null;
				}
			}
			return result;
		}
		
		return new LiteralExpression(inst, tb, left.getSP(), totalConstant);
	}
	private ExpressionNode createOptimalConstantNode(SourcePosition sp, double value) {
		// Проверяем, является ли значение целым числом
		if(value==(long)value) {
			// Целое число - используем long
			return new LiteralExpression(inst, tb, sp, (long) value);
		}
		else {
			// Дробное число - используем double
			return new LiteralExpression(inst, tb, sp, value);
		}
	}
	private void collectAdditiveTerms(ExpressionNode node, List<ExpressionNode> positiveTerms, List<ExpressionNode> negativeTerms) {
		if (node instanceof BinaryExpression) {
			BinaryExpression bin = (BinaryExpression) node;
			Operator op = bin.getOperator();

			if (op == Operator.PLUS || op == Operator.MINUS) {
				// Рекурсивно собираем термы из левой части
				collectAdditiveTerms(bin.getLeft(), positiveTerms, negativeTerms);

				// Для правой части: PLUS добавляет как положительное, MINUS добавляет как отрицательное
				if (op == Operator.PLUS) {
					collectAdditiveTerms(bin.getRight(), positiveTerms, negativeTerms);
				} else {
					collectAdditiveTerms(bin.getRight(), negativeTerms, positiveTerms);
				}
				return;
			}
		}

		if (node instanceof UnaryExpression) {
			UnaryExpression unary = (UnaryExpression) node;
			if (unary.getOperator() == Operator.MINUS) {
				// Унарный минус - добавляем как отрицательное слагаемое
				collectAdditiveTerms(unary.getOperand(), negativeTerms, positiveTerms);
				return;
			}
		}

		// Базовый случай: простой терм добавляем как положительное слагаемое
		positiveTerms.add(node);
	}
	private ExpressionNode optimizeExpression(ExpressionNode node) throws CompileException {
		// Оптимизация цепочек примитивных приведений типов
		if (node instanceof CastExpression) {
			CastExpression leftCast = (CastExpression)node;
			// Если операнд - тоже приведение типа
			ExpressionNode operand = optimizeExpression(leftCast.getOperand());
			CastExpression result = new CastExpression(inst, tb, node.getSP(), leftCast.getType(), operand);
			
			if(operand instanceof CastExpression) {
				CastExpression rightCast = (CastExpression)operand;
				// Если оба типа примитивные
				if (leftCast.getType().isPrimitive() && rightCast.getType().isPrimitive()) {
					// Если внутреннее приведение - расширяющее, его можно убрать
					if (leftCast.getType().getSize() <= rightCast.getType().getSize()) {
						return optimizeExpression(new CastExpression(inst, tb, node.getSP(), leftCast.getType(), rightCast.getOperand()));
					}
				}
			}
			else if(operand instanceof LiteralExpression) {
				LiteralExpression le = (LiteralExpression) operand;
				VarType newType = leftCast.getType();
				
				Object value = null;
				if(VarType.BOOLEAN == newType) {
					value = (byte)(le.getNumValue() & 0x01);
				}
				else if(newType.isInteger()) {
					value = (long)(le.getNumValue() & ((1l<<(newType.getSize()*8))-1));
				}
				else if(VarType.FIXED == newType) {
					double tmp = le.getValue() instanceof Double ? (Double)le.getValue() : ((Number)le.getValue()).doubleValue();
					// Ограничиваем целую часть диапазоном FIXED (Q7.8)
					value = Math.max(VarType.FIXED_MIN, Math.min(VarType.FIXED_MAX, tmp));
				}
				if(null != value) {
					return new LiteralExpression(inst, tb, sp, (Number)value, newType);
				}
			}
			return result;
		}
		
		if (node instanceof InstanceOfExpression) {
			InstanceOfExpression ioe = (InstanceOfExpression)node;

			// Проверка Object справа (все объекты - экземпляры Object)
			if (ioe.getRightType() != null && ioe.getRightType().isClassType() && "Object".equals(ioe.getRightType().getClassName()))
				return new LiteralExpression(inst, tb, node.getSP(), true);
			
			return ioe;
		}
		
		// Оптимизация унарных операций
		if (node instanceof UnaryExpression) {
			ExpressionNode optimized = optimizeUnary((UnaryExpression)node);
			if(null!=optimized) {
				return optimized;
			}
		}

		// Оптимизация бинарных операций
		if (node instanceof BinaryExpression) {
			BinaryExpression bin = (BinaryExpression)node;
			ExpressionNode left = optimizeExpression(bin.getLeft());
			ExpressionNode right = optimizeExpression(bin.getRight());
			ExpressionNode optimizedNode = optimizeOperationChain(left, bin.getOperator(), right);
			if(null!=optimizedNode) {
				return optimizedNode;
			}
		}

		return node;
	}
	
	
	// Оптимизация выражения с использованием Scope (поздний этап).
	// Осторожно с новыми инстансами выражений, теряем проинициализированные при семантическом анализе поля.
	public ExpressionNode optimizeWithScope(Scope scope, CodeGenerator cg) throws CompileException {
		if(this instanceof QualifiedPathExpression) {
			QualifiedPathExpression qpe = (QualifiedPathExpression)this;
			if(null!=qpe.getResolvedExpr()) {
				ExpressionNode result = qpe.getResolvedExpr();
				ExpressionNode optimizedExpr = result.optimizeWithScope(scope, cg);
				if(null!=optimizedExpr) {
					return optimizedExpr;
				}
				else {
					return result;
				}
			}
		}
		
		if(this instanceof CastExpression) {
			CastExpression cast = (CastExpression)this;
			ExpressionNode operand = cast.getOperand();
			if(operand instanceof LiteralExpression && (((LiteralExpression)operand).getType().isNumeric())) {
				LiteralExpression result = new LiteralExpression(inst, tb, sp, (Number)((LiteralExpression)operand).getValue(), cast.getType());
				result.valueTruncate();
				result.rePostAnalyze(scope, cg, cgScope);
				return result;
			}
			else if(operand instanceof CastExpression) {
				VarType prevCastType = ((CastExpression)operand).getType();
				if(type.isPrimitive() && prevCastType.isPrimitive() && type.getSize()>=prevCastType.getSize()) {
					return operand;
				}
			}
			else {
				ExpressionNode newOperand = cast.getOperand().optimizeWithScope(scope, cg);
				if(null!=newOperand) {
					newOperand.rePostAnalyze(scope, cg, cgScope);
					operand = newOperand;
				}
			}
			return null;
		}

		// Заменяем переменные на их значения из Scope (если они final и известны)
		if (this instanceof VarFieldExpression) {
			VarFieldExpression vfe = (VarFieldExpression)this;
			if(vfe.getTargetScope() instanceof ExceptionScope) {
				LiteralExpression result = new LiteralExpression(inst, tb, sp, ((ExceptionScope)vfe.getTargetScope()).getValueIndex(vfe.getName()));
				result.rePostAnalyze(scope, cg, vfe.getCGScope());
				return result;
			}
			else if(vfe.getSymbol() instanceof AstHolder) {
				AstNode node = ((AstHolder)vfe.getSymbol()).getNode();
				if(node instanceof VarNode) {
					VarNode vNode = (VarNode)node;
					if (vNode.isFinal() && VarType.CSTR != vNode.getType() && vNode.getInitializer() instanceof LiteralExpression) {
						
						LiteralExpression result = new LiteralExpression(	inst, tb, sp,
																			(Number)((LiteralExpression)((VarNode) node).getInitializer()).getValue(),
																			vNode.getType());
						result.rePostAnalyze(scope, cg, cgScope);
						return result;
					}
				}
				else if(node instanceof FieldNode) {
					FieldNode fNode = (FieldNode)node;
					if(fNode.isFinal() && VarType.CSTR != fNode.getType() && fNode.getInitializer() instanceof LiteralExpression) {
						
						LiteralExpression result = new LiteralExpression(	inst, tb, sp,
																			(Number)((LiteralExpression)((FieldNode) node).getInitializer()).getValue(),
																			fNode.getType());
						result.rePostAnalyze(scope, cg, cgScope);
						return result;
					}
				}
			}
		}
		
		if (this instanceof InstanceOfExpression) {
			InstanceOfExpression ioe = (InstanceOfExpression)this;

			// Оптимизация через флаг из postAnalyze
			if (ioe.isFulfillsContract()) {
				ExpressionNode result = new LiteralExpression(inst, tb, sp, true);
				result.rePostAnalyze(scope, cg, cgScope);
				return result;
			}

			// Оптимизация для final объектов
			if (ioe.getLeft() instanceof VarFieldExpression) {
				if(ioe.getLeftType().isPrimitive() && ioe.getLeftType() == ioe.getRightType()) {
					ExpressionNode result = new LiteralExpression(inst, tb, sp, true);
					result.rePostAnalyze(scope, cg, cgScope);
					return result;
				}

				VarFieldExpression varExpr = (VarFieldExpression)ioe.getLeft();
				Symbol varSymbol = varExpr.getSymbol();

				if(null!=varSymbol && varSymbol.isFinal() && ioe.getLeftType()!=null && VarType.EXCEPTION!=ioe.getLeftType() && ioe.getRightType()!=null) {
					VarType leftType = ioe.getLeftType();
					if(varSymbol instanceof VarSymbol) {
						AstNode node = ((VarSymbol)varSymbol).getNode();
						if(node instanceof VarNode) {
							ExpressionNode expr = ((VarNode)node).getInitializer();
							if(null != expr) leftType = expr.getType();
						}
						else if(node instanceof FieldNode) {
							ExpressionNode expr = ((FieldNode)node).getInitializer();
							if(null != expr) leftType = expr.getType();
						}
					}

					// Точное совпадение типов
					if(leftType==ioe.getRightType()) {
						ExpressionNode result = new LiteralExpression(inst, tb, sp, true);
						result.rePostAnalyze(scope, cg, cgScope);
						return result;
					}

					// Массивы одинаковой размерности
					if (leftType.isArray() && ioe.getRightType().isArray()) {
						// Совпадает размерность?
						if (leftType.getArrayDepth() != ioe.getRightType().getArrayDepth()) {
							ExpressionNode result = new LiteralExpression(inst, tb, sp, false);
							result.rePostAnalyze(scope, cg, cgScope);
							return result;
						}

						// Object[] совместим с любым массивом
						if (ioe.getRightType().isObject()) {
							ExpressionNode result = new LiteralExpression(inst, tb, sp, true);
							result.rePostAnalyze(scope, cg, cgScope);
							return result;
						}

						// Проверка типа элементов
						if (leftType.getClassName().equals(ioe.getRightType().getClassName())) {
							ExpressionNode result = new LiteralExpression(inst, tb, sp, true);
							result.rePostAnalyze(scope, cg, cgScope);
							return result;
						}
						
						// Все остальные случаи -> false
						ExpressionNode result = new LiteralExpression(inst, tb, sp, false);
						result.rePostAnalyze(scope, cg, cgScope);
						return result;
					}
				}
			}
			return ioe;
		}
		
		if(this instanceof PropertyExpression) {
			PropertyExpression pe = (PropertyExpression)this;
			if(Property.item==pe.getProperty() && pe.getArguments().get(0) instanceof LiteralExpression) {
				TypeReferenceExpression tre = (TypeReferenceExpression)pe.getTargetExpr();
				
				String value = ((EnumScope)tre.getScope()).getValue((int)((LiteralExpression)pe.getArguments().get(0)).getNumValue());
				EnumExpression result = new EnumExpression(inst, tb, tre, value);
				result.rePostAnalyze(scope, cg, cgScope);
				return result;
			}
			else if(Property.index==pe.getProperty() && 0==pe.getArguments().size()) {
				if(pe.getTargetExpr() instanceof EnumExpression) {
					EnumExpression ee = (EnumExpression)pe.getTargetExpr();
					ExpressionNode result = new LiteralExpression(inst, tb, sp, ((EnumExpression)ee).getIndex());
					result.rePostAnalyze(scope, cg, cgScope);
					return result;
				}
				else if(pe.getTargetExpr() instanceof VarFieldExpression) {
					ExpressionNode optimized = enumVarFieldToLiteral((VarFieldExpression)pe.getTargetExpr());
					if(null!=optimized) {
						return optimized;
					}
				}
			}
			else if(Property.size==pe.getProperty() && 0==pe.getArguments().size()) {
				TypeReferenceExpression tre = (TypeReferenceExpression)pe.getTargetExpr();
				EnumScope es = ((EnumScope)tre.getScope());
				ExpressionNode result = new LiteralExpression(inst, tb, sp, es.getSize());
				result.rePostAnalyze(scope, cg, cgScope);
				return result;
			}
		}
		
		// Ошибка - совершенно не логично, в константу мы можем конвертировать PropertyExpression и никак не EnumExpression
		// Вместо этого стоит расширять функционал if(this instanceof PropertyExpression) {
//		if(this instanceof EnumExpression) {
//			return new LiteralExpression(tb, mc, ((EnumExpression)this).getIndex());
//		}
		
		if (this instanceof BinaryExpression) {
			BinaryExpression bin = (BinaryExpression) this;

			if(bin.getRight() instanceof TernaryExpression) {
				TernaryExpression te = (TernaryExpression)bin.getRight();
				if(	VarType.BOOLEAN==te.getCondition().getType() &&
					te.getTrueExpr() instanceof LiteralExpression && te.getFalseExpr() instanceof LiteralExpression) {
					
					LiteralExpression tle = (LiteralExpression)te.getTrueExpr();
					LiteralExpression fle = (LiteralExpression)te.getFalseExpr();
					if(VarType.BYTE==tle.getType() && VarType.BYTE==fle.getType() && tle.getBooleanValue() && !fle.getBooleanValue()) {
						BinaryExpression result = BinaryExpression.create(	inst, tb, sp, bin.getLeft(), bin.getOperator(),
																			new CastExpression(inst, tb, sp, VarType.BYTE, te.getCondition()));
						
						result.rePostAnalyze(scope, cg, cgScope);
						return result;
					}
				}
			}

			if(bin instanceof ComparisonExpression && bin.getLeft().getType().isEnum() && bin.getRight().getType().isEnum()) {
				int value1 = -1;
				int value2 = -1;
				if(bin.getLeft() instanceof EnumExpression) {
					value1 = ((EnumExpression)bin.getLeft()).getIndex();
				}
				else if(bin.getLeft() instanceof VarFieldExpression) {
					LiteralExpression optimized = enumVarFieldToLiteral((VarFieldExpression)bin.getLeft());
					if(null!=optimized) value1 = (int)optimized.getNumValue();
				}
				if(bin.getRight() instanceof EnumExpression) {
					value2 = ((EnumExpression)bin.getRight()).getIndex();
				}
				else if(bin.getRight()instanceof VarFieldExpression) {
					LiteralExpression optimized = enumVarFieldToLiteral((VarFieldExpression)bin.getRight());
					if(null!=optimized) value2 = (int)optimized.getNumValue();
				}
				if(-1!=value1 && -1!=value2) {
					// Учитываем тип операции
					ExpressionNode result = BinaryExpression.create(inst, tb, sp, new LiteralExpression(inst, tb, sp, value1), bin.getOperator(),
																	new LiteralExpression(inst, tb, sp, value2));
					result.rePostAnalyze(scope, cg, cgScope);
					ExpressionNode optimized = result.optimizeWithScope(scope, cg);
					if(null==optimized) {
						return result;
					}
					optimized.rePostAnalyze(scope, cg, cgScope);
					return optimized;
				}
			}

			ExpressionNode optimizedNode = optimizeOperationChain(bin.getLeft(), bin.getOperator(), bin.getRight());
			if(null!=optimizedNode) {
				if(optimizedNode instanceof ComparisonExpression) {
					ComparisonExpression ce = (ComparisonExpression)optimizedNode;
					if(ce.getLeft() instanceof EnumExpression && ce.getRight() instanceof EnumExpression) {
						if(Operator.EQ==ce.getOperator() || Operator.NEQ==ce.getOperator()) {
							EnumExpression left = (EnumExpression)ce.getLeft();
							EnumExpression right = (EnumExpression)ce.getRight();
							if(left.getTargetScope()==right.getTargetScope()) {
								optimizedNode = new LiteralExpression(inst, tb, left.getSP(), left.getIndex()==right.getIndex()^Operator.EQ!=ce.getOperator());
								optimizedNode.rePostAnalyze(scope, cg, cgScope);
								return optimizedNode;
							}							
						}
					}
				}
				// Заменяем старый CGScope на новый
				optimizedNode.rePostAnalyze(scope, cg, cgScope);
				//optimizedNode.rePostAnalyze(scope, cg, bin.getCGScope());
				return optimizedNode;
			}
			return null;
		}
		
		if(this instanceof UnaryExpression) {
			UnaryExpression ue = (UnaryExpression)this;
			if(Operator.NOT == ue.getOperator() && ue.getOperand() instanceof LiteralExpression) {
				ExpressionNode result = new LiteralExpression(inst, tb, sp, !((LiteralExpression)ue.getOperand()).getBooleanValue());
				result.rePostAnalyze(scope, cg, cgScope);
				return result;
			}
		}
		return null;
	}

	private LiteralExpression enumVarFieldToLiteral(VarFieldExpression vfe)	{
		if(vfe.getSymbol().isFinal() && vfe.getSymbol() instanceof AstHolder) {
			AstNode node = ((AstHolder)vfe.getSymbol()).getNode();
			if(node instanceof InitNodeHolder) {
				InitNodeHolder inh = (InitNodeHolder)node;
				if(inh.getInitNode() instanceof EnumExpression) {
					return new LiteralExpression(inst, tb, vfe.getSP(), ((EnumExpression)inh.getInitNode()).getIndex());
				}
			}
		}
		return null;
	}

	private ExpressionNode optimizeMultiplicativeChain(ExpressionNode left, Operator op, ExpressionNode right) throws CompileException {
		if (left instanceof LiteralExpression && right instanceof LiteralExpression) {
			LiteralExpression lle = ((LiteralExpression)left);
			LiteralExpression rle = ((LiteralExpression)right);
			Object leftVal = lle.getValue();
			Object rightVal = rle.getValue();

			if (leftVal instanceof Number && rightVal instanceof Number) {
				if (leftVal instanceof Double || rightVal instanceof Double) {
					double a = ((Number)leftVal).doubleValue();
					double b = ((Number)rightVal).doubleValue();
					
					switch (op) {
						case MULT: {
							return new LiteralExpression(inst, tb, left.getSP(), a * b);
						}
						case DIV: {
							if(0d!=b) {
								LiteralExpression result =  new LiteralExpression(inst, tb, left.getSP(), a / b);
								if(result.getType().isInteger() || (null!=type && type.isFixedPoint())) return result;
							}
							return null;
						}
						case MOD: {
							return new LiteralExpression(inst, tb, left.getSP(), a % b);
						}
						default: {
							throw new IllegalArgumentException();
						}
					}
				}
				else {
					long a = ((Number)leftVal).longValue();
					long b = ((Number)rightVal).longValue();
					switch (op) {
						case MULT: {
							return new LiteralExpression(inst, tb, left.getSP(), a * b);
						}
						case DIV:	{
							if(0!=b) {
								LiteralExpression result = new LiteralExpression(inst, tb, left.getSP(), a / b);
								if(result.getType().isInteger() || (null!=type && type.isFixedPoint())) return result;
							}
							return null;
						}
						case MOD: {
							return new LiteralExpression(inst, tb, left.getSP(), a % b);
						}
						default: {
							throw new IllegalArgumentException();
						}
					}
				}
			}
		}

		// Замена умножения/деления на степени двойки сдвигами
		if(op==Operator.MULT || op==Operator.DIV) {
			ExpressionNode expr1 = left;
			ExpressionNode expr2 = right;
			if(expr1 instanceof LiteralExpression && op.isCommutative()) {
				expr1 = right;
				expr2 = left;
			}
			if(null!=expr1.getType() && expr1.getType().isInteger() && expr2 instanceof LiteralExpression) {
				if(((LiteralExpression)expr2).getType().isInteger()) {
					int shift = NumUtils.getPowerOfTwo(((LiteralExpression)expr2).getNumValue());
					if(0==shift) {
						return expr1;
					}
					if(0<shift && 64>shift) {
						return BinaryExpression.create(	inst, tb, left.getSP(), expr1, op==Operator.MULT ? Operator.SHL : Operator.SHR,
														new LiteralExpression(inst, tb, left.getSP(), shift));
					}
				}
			}
		}

		if(Operator.MOD==op) {
			return null;
		}
		
		// Собираем все термы multiplicative цепочки
		List<ExpressionNode> numerators = new ArrayList<>();   // Числители (умножения)
		List<ExpressionNode> denominators = new ArrayList<>(); // Знаменатели (деления)
		// Собираем термы из левой части
		collectMultiplicativeTerms(left, numerators, denominators);

		// Добавляем правую часть в соответствующую группу
		if(op==Operator.MULT) numerators.add(right);
		else denominators.add(right);

		// Разделяем на константы и переменные
		double totalConstant = 1.0;
		List<ExpressionNode> varNumerators = new ArrayList<>();
		List<ExpressionNode> varDenominators = new ArrayList<>();
		
		// Обрабатываем числители
		for(ExpressionNode term : numerators) {
			if(term instanceof LiteralExpression && ((LiteralExpression)term).getValue() instanceof Number) {
				Number num = (Number)((LiteralExpression)term).getValue();
				// Проверяем, что число целое
				if(num.doubleValue()!=Math.floor(num.doubleValue())) {
					// Если дробное - не сворачиваем, оставляем как переменную
					varNumerators.add(term);
				}
				else {
					totalConstant *= num.doubleValue();
				}
			}
			else {
				varNumerators.add(term);
			}
		}

		// Обрабатываем знаменатели
		for(ExpressionNode term : denominators) {
			if(term instanceof LiteralExpression && ((LiteralExpression)term).getValue() instanceof Number) {
				Number num = (Number)((LiteralExpression)term).getValue();
				double value = num.doubleValue();
				if(0.0==value) {
					return BinaryExpression.create(inst, tb, left.getSP(), left, op, right);
				}
				// Проверяем, что число целое
				if(num.doubleValue()!=Math.floor(num.doubleValue())) {
					// Если дробное - не сворачиваем, оставляем как переменную
					varDenominators.add(term);
				}
				// Проверяем, что результат деления целый
				else if (0!=(totalConstant % num.longValue())) {
					// Если не целое - не сворачиваем, оставляем как переменную
					varDenominators.add(term);
				}
				else {
					totalConstant /= num.longValue();
				}
			}
			else {
				varDenominators.add(term);
			}
		}

		if(0.0==totalConstant) {
			// Умножение на 0 - возвращаем 0
			return new LiteralExpression(inst, tb, left.getSP(), 0);
		}
		double reciprocalValue = 1.0 / totalConstant;
		
		// Строим результирующее выражение
		ExpressionNode result = null;
		// Добавляем переменные числители
		for(ExpressionNode varTerm : varNumerators) {
			result = (result==null ? varTerm : BinaryExpression.create(inst, tb, left.getSP(), result, Operator.MULT, varTerm));
		}
		
		// Добавляем константу (умножение или деление)
		if(1.0!=totalConstant) {
			if(reciprocalValue>=1.0 && countDecimalDigits(reciprocalValue)<countDecimalDigits(totalConstant)) {
				ExpressionNode divisorNode = createOptimalConstantNode(left.getSP(), reciprocalValue);
				result = (result == null ? 
						BinaryExpression.create(inst, tb, left.getSP(), createOptimalConstantNode(left.getSP(), 1), Operator.DIV, divisorNode) :
						BinaryExpression.create(inst, tb, left.getSP(), result, Operator.DIV, divisorNode));
			}
			else {
				// Оставляем как есть (не точное значение)
				ExpressionNode constantNode = createOptimalConstantNode(left.getSP(), totalConstant);
				result = (result==null ? constantNode : BinaryExpression.create(inst, tb, left.getSP(), result, Operator.MULT, constantNode));
			}
		}
		
		// Добавляем деление на переменные
		for(ExpressionNode denominator : varDenominators) {
			result = (result == null ?
					BinaryExpression.create(inst, tb, left.getSP(), createOptimalConstantNode(left.getSP(), 1), Operator.DIV, denominator) :
					BinaryExpression.create(inst, tb, left.getSP(), result, Operator.DIV, denominator));
		}

		if(null==result) {
			result = createOptimalConstantNode(left.getSP(), totalConstant);
		}
		
		// Отменяем оптимизацию если получено дробное число при делении. Пример ошибки delta*13/100 -> delta*0.13
		// При этом мы ничего не знаем о типе delta, а он может быть int, а не fixed
		// TODO в общем не простая задачка, пока думаю просто отключить подобную оптимизацию
		if(Operator.DIV==op && (null==type || !type.isFixedPoint())) {
			if(result instanceof LiteralExpression) {
				if(!((LiteralExpression)result).getType().isInteger()) {
					return null;
				}
			}
			else if(result instanceof BinaryExpression) {
				BinaryExpression be = (BinaryExpression)result;
				if(be.getLeft() instanceof LiteralExpression) {
					if(!((LiteralExpression)be.getLeft()).getType().isInteger()) {
						return null;
					}
				}
				if(be.getRight() instanceof LiteralExpression) {
					if(!((LiteralExpression)be.getRight()).getType().isInteger()) {
						return null;
					}
				}
			}
		}
		
		// Проверяем на эквивалентность выражению на входе
		if(result instanceof BinaryExpression) {
			BinaryExpression be = (BinaryExpression)result;
			if(be.getOperator()==op && be.getLeft().equals(left) && be.getRight().equals(right)) {
				return null;
			}
			if(Operator.MULT==op && be.getOperator()==op && be.getLeft().equals(right) && be.getRight().equals(left)) {
				return null;
			}

		}
		return result;
	}
	private int countDecimalDigits(double value) {
		if(value == (long)value) return 0;

		String str = String.valueOf(value);
		int dotPos = str.indexOf('.');
		if(dotPos==-1) return 0;

		int end = str.length() - 1;
		while (end>dotPos && str.charAt(end)=='0') {
			end--;
		}
		return end-dotPos;
	}
	private void collectMultiplicativeTerms(ExpressionNode node, List<ExpressionNode> numerators, List<ExpressionNode> denominators) {
		if (node instanceof BinaryExpression) {
			BinaryExpression bin = (BinaryExpression) node;
			Operator op = bin.getOperator();

			if (op == Operator.MULT || op == Operator.DIV) {
				// Рекурсивно собираем термы из левой части
				collectMultiplicativeTerms(bin.getLeft(), numerators, denominators);

				// Для правой части: MULT добавляет в числители, DIV добавляет в знаменатели
				if (op == Operator.MULT) {
					collectMultiplicativeTerms(bin.getRight(), numerators, denominators);
				} else {
					collectMultiplicativeTerms(bin.getRight(), denominators, numerators);
				}
				return;
			}
		}

		// Базовый случай: простой терм добавляем в числители
		numerators.add(node);
	}

	private ExpressionNode optimizeBitwiseChain(ExpressionNode left, Operator op, ExpressionNode right) {
		// Константное свертывание
		if (left instanceof LiteralExpression && right instanceof LiteralExpression) {
			Object leftVal = ((LiteralExpression)left).getValue();
			Object rightVal = ((LiteralExpression)right).getValue();

			if (leftVal instanceof Number && rightVal instanceof Number) {
				long a = ((Number)leftVal).longValue();
				long b = ((Number)rightVal).longValue();
				long result;
				switch (op) {
					case BIT_AND: result = a & b; break;
					case BIT_OR:  result = a | b; break;
					case BIT_XOR: result = a ^ b; break;
					case SHL: result = a << b; break;
					case SHR: result = a >> b; break;
					default: throw new IllegalArgumentException();
				}
				return new LiteralExpression(inst, tb, left.getSP(), result);
			}
		}
		return null;
	}
	
	// Склеиваем выражения вида literal cstr + literal constant
	//TODO: Добавить механизм подсчета использования строк, и не схлопывать если часто используется и
	//больше 6 символов(расход на загрузку в регистры и дополнительный вызов - хорошо бы брать значение из платформы)
	protected ExpressionNode optimizeStringConcat(ExpressionNode left, ExpressionNode right) {
		final int MAX_LENGTH = (OptimizationType.SPEED==inst.getOptimizationType() ? 128 : 32);

		String leftStr = (left instanceof LiteralExpression ? ((LiteralExpression)left).getStringValue() : null);
		String rightStr = (right instanceof LiteralExpression ? ((LiteralExpression)right).getStringValue() : null);

		if(null!=leftStr && null!=rightStr) {
			// Не схлопываем большие строки
			if((leftStr.length()+rightStr.length())<=MAX_LENGTH) {
				return new LiteralExpression(inst, tb, left.getSP(), leftStr + rightStr);
			}
		}
		return new CstrConcatExpression(inst, tb, left.getSP(), left, right);
	}	
	
	ExpressionNode optimizeUnary(UnaryExpression ue) {
		Operator op = ue.getOperator();
		ExpressionNode operand = ue.getOperand();
		
		if(operand instanceof LiteralExpression) {
			Object value = ((LiteralExpression)operand).getValue();
			if (Operator.MINUS == op  && value instanceof Number) {
				if(value instanceof Integer) return new LiteralExpression(inst, tb, ue.getSP(), -(Integer)value);
				else if(value instanceof Long) return new LiteralExpression(inst, tb, ue.getSP(), -(Long)value);
				else if(value instanceof Double) return new LiteralExpression(inst, tb, ue.getSP(), -(Double)value);
			}
			else if (Operator.NOT == op && value instanceof Boolean) {
				if(value instanceof Boolean) return new LiteralExpression(inst, tb, ue.getSP(), !(Boolean)value);
			}
			else if (Operator.PLUS == op) {
				return operand;
			}
		}
		return null;
	}
	
	private ExpressionNode parseUnary() throws CompileException {
		// Обработка приведения типов (type)expr
		if(tb.match(Delimiter.LEFT_PAREN)) {
			consumeToken(tb);
			VarType type = checkPrimtiveType();
			if(null==type) type = checkClassType();
			if(null!=type) type = checkArrayType(type);

			if(null!=type) {
				if(tb.match(Delimiter.RIGHT_PAREN)) {
					consumeToken(tb, Delimiter.RIGHT_PAREN);
					ExpressionNode expr = parseUnary();
					return new CastExpression(inst, tb, sp, type, expr);
				}
				tb.back();
				
				ExpressionNode result = parseBinary(0);
				consumeToken(tb, Delimiter.RIGHT_PAREN);
				return result;
			}
			else {
				tb.back();
			}
		}
		
		if (tb.match(TokenType.OPERATOR)) {
			Operator operator = ((Operator)tb.current().getValue()); //TODO check it
			
			if(operator.isUnary()) {
				consumeToken(tb);
				return new UnaryExpression(inst, tb, tb.getSP(), operator, parseUnary());
			}
			else if (operator == Operator.MINUS && tb.match(TokenType.NUMBER)) {
				// Схлопываем "-число" в LiteralExpression с отрицательным значением
				consumeToken(tb); // Потребляем минус
				Token numberToken = consumeToken(tb, TokenType.NUMBER);
				Number value = (Number) numberToken.getValue();
				// Меняем знак
				if (value instanceof Integer) {
					return new LiteralExpression(inst, tb, sp, -value.intValue());
				} else if (value instanceof Long) {
					return new LiteralExpression(inst, tb, sp, -value.longValue());
				} else if (value instanceof Double) {
					return new LiteralExpression(inst, tb, sp, -value.doubleValue());
				}
			}
			else if (operator == Operator.INC || operator == Operator.DEC) {
				consumeToken(tb);
				Operator realOp = (operator == Operator.INC) ? Operator.PRE_INC : Operator.PRE_DEC;
				return new UnaryExpression(inst, tb, tb.getSP(), realOp, parseUnary());
			}
		}
		return parsePostfix();
	}
	
	private ExpressionNode parsePostfix() throws CompileException {
		ExpressionNode expr = parsePrimary();
        
		while (true) {
			if (tb.match(TokenType.OPERATOR)) { // Обработка постфиксных операторов ++ и --
				Operator operator = (Operator)tb.current().getValue();
				if (operator == Operator.INC || operator == Operator.DEC) {
					consumeToken(tb);
					Operator realOp = (operator == Operator.INC) ? Operator.POST_INC : Operator.POST_DEC;
					expr = new UnaryExpression(inst, tb, tb.getSP(), realOp, expr);
					continue;
				}
				break;
			}
			else {
				break;
			}
		}

		return expr;
    }

	
	private ExpressionNode parsePrimary() throws CompileException {
		Token token = tb.current();
        
//TODO сырая реализация - нужно использовать QualifiedExpression
		if(tb.match(J8BKeyword.NEW)) {
			consumeToken(tb); // Потребляем 'new'

			VarType type = checkPrimtiveType();
			if(null!=type) {
				List<ExpressionNode> arrDimensions = parseArrayDimensions();
				if(null!=arrDimensions) {
					for(int i=0; i<arrDimensions.size(); i++) {
						type = VarType.arrayOf(type);
					}

					ArrayInitExpression aie = null;
					if(tb.match(Delimiter.LEFT_BRACE)) {
						aie = new ArrayInitExpression(inst, tb, tb.getSP(), type);
					}
					return new NewArrayExpression(inst, tb, tb.getSP(), type, arrDimensions, aie);
				}
				else {
					throw new CompileException("Invalid 'new' expression - expected array dimensions after primitive type");
				}
			}
			return parseFullQualifiedExpression(tb, true);			
/*			
			QualifiedPathExpression qpe = parseFullQualifiedExpression(tb);
			if(qpe.isArrayPath()) {
				return new NewArrayExpression(inst, tb, sp, qpe);
			}
			else {
				return new NewExpression(inst, tb, sp, qpe);
			}*/
/*			
			VarType type = checkPrimtiveType();
			if(null!=type) {
				List<ExpressionNode> arrDimensions = parseArrayDimensions();
				if(null!=arrDimensions) {
					for(int i=0; i<arrDimensions.size(); i++) {
						type = VarType.arrayOf(type);
					}

					ArrayInitExpression aie = null;
					if(tb.match(Delimiter.LEFT_BRACE)) {
						aie = new ArrayInitExpression(inst, tb, tb.getSP(), type);
					}
					return new NewArrayExpression(inst, tb, tb.getSP(), type, arrDimensions, aie);
				}
				else {
					throw new CompileException("Invalid 'new' expression - expected array dimensions after primitive type");
				}
			}
			else {
				List<String> ids = new ArrayList<>();
				while(true) {
					if(tb.match(TokenType.IDENTIFIER)) {
						ids.add(tb.consume().getStringValue());
					}
					else if(tb.match(Delimiter.LEFT_PAREN)) {
						return new NewExpression(inst, tb, sp, null);//ids);
					}
					else if(tb.match(Delimiter.LEFT_BRACKET)) {
						return new NewArrayExpression(inst, tb, tb.getSP(), null);// ids);
					}
					else {
						throw new CompileException("Invalid 'new' expression - expected constructor parentheses or array brackets");
					}
				}
			}*/
/*			VarType type = checkPrimtiveType();
			if(null != type) {
				List<ExpressionNode> arrDimensions = parseArrayDimensions(); //TODO
				for(int i=0; i<arrDimensions.size(); i++) {
					type = VarType.arrayOf(type);
				}
				
				ArrayInitExpression aie = null;
				if(tb.match(Delimiter.LEFT_BRACE)) {
					aie = new ArrayInitExpression(tb, mc, type);
				}
				return new NewArrayExpression(tb, mc, type, arrDimensions, aie);
			}
			else {
				// Парсим имя класса
				TypeReferenceExpression expr = parseTypeReference();
				return new NewExpression(tb, mc, expr, parseIndices(tb));
			}*/
		}
		if(tb.match(TokenType.NUMBER) || tb.match(TokenType.STRING) || tb.match(TokenType.CHARACTER) || tb.match(TokenType.LITERAL)) {
			consumeToken(tb);
			return new LiteralExpression(inst, tb, sp, token.getValue());
		}
		else if(tb.match(Delimiter.LEFT_PAREN)) {
			consumeToken(tb);
			ExpressionNode expr = parse();
			consumeToken(tb, Delimiter.RIGHT_PAREN);
			return expr;
		}
		else if(tb.match(TokenType.IDENTIFIER) || tb.match(TokenType.OOP, J8BKeyword.THIS)) {
			return parseFullQualifiedExpression(tb, false);
		}
		else {
			throw new CompileException("Unexpected token in expression: " + token, tb.current().getSP());
        }
    }
	
/*	private ExpressionNode parseMethodCall(ExpressionNode target) throws CompileException {
		// Проверяем, является ли target MemberAccessExpression или VariableExpression
		String methodName;
		if(target instanceof FieldAccessExpression) {
			methodName = ((FieldAccessExpression)target).getFieldName();
			target = ((FieldAccessExpression)target).getTarget();
		}
		else if(target instanceof VarFieldExpression) {
			methodName = ((VarFieldExpression)target).getValue();
			target = null; // Статический вызов
		}
		else {
			throw new CompileException("Invalid method call target", tb.current().getSP());
		}

		List<ExpressionNode> args = parseArguments(tb);
		return new MethodCallExpression(tb, mc, target, methodName, args);
	}*/
	
	protected boolean isUnaryOperationValid(VarType type, Operator op) {
		switch (op) {
			case NOT: return VarType.BOOLEAN == type;
			case BIT_NOT: return type.isInteger();
			case PLUS:
			case MINUS: return type.isNumeric();
			default: return false;
		}
	}

	public VarType getType() {
		if(null!=type) return type;
		debugAST(this, DECLARE, true, "type is null");
		return null;
	}
	
	public String getQualifiedPath() {
		return "";
	}
	
	@Override
	public boolean preAnalyze() {
		return false;
	}

	@Override
	public boolean declare(Scope scope) {
		return true;
	}

	public boolean rePostAnalyze(Scope scope, CodeGenerator cg, CGScope oldCGScope) {
		cgScope = oldCGScope;
		return postAnalyze(scope, cg, oldCGScope.getParent());
		//TODO в postAnalyze вероятно лежат артефакты if(null!=cgScope) cgScope.disable();
		//Теперь мы выполняем замену, но что если мы по какой-то причине не нашли старый объект и только добавили новый?
		//Проверить после реализации примеров с широким функционалом
	}

	@Override
	public boolean postAnalyze(Scope scope, CodeGenerator cg, CGScope _cgScope) {
		return false;
	}

	@Override
	public Object codeGen(CodeGenerator cg, boolean toAccum, CGExcs excs) throws CompileException {
		throw new CompileException("Not supported here.");
	}

	@Override
	public List<AstNode> getChildren() {
		return null;
	}
	
	public String getFullInfo() {
		return toString();
	}

	public CGCells getCells() {
		return ((CGCellsScope)symbol.getCGScope()).getCells();
	}
	
	@Override
	public boolean equals(Object obj) {
		if(obj instanceof ExpressionNode) {
			throw new UnsupportedOperationException("Not realized comparation for " + this.getFullInfo() + " and " + ((ExpressionNode)obj).getFullInfo());
		}
		else throw new UnsupportedOperationException("Not realized comparation for " + this.getFullInfo() + " and " + obj.toString());
	}
}
