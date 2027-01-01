package com.example;
import java.math.*;
final class Calculator {
 private final String s;private int p;
 private static final MathContext MC=new MathContext(14,RoundingMode.HALF_EVEN);
 private Calculator(String s){this.s=s.replace("×","*").replace("÷","/").replace("−","-").replace(" ","");}
 static String calculate(String expression){
  Calculator c=new Calculator(expression); BigDecimal b=c.sum();if(c.p!=c.s.length())throw new IllegalArgumentException("Invalid expression");
  if(b.precision()-b.scale()>48 || b.scale()>48) return b.round(MC).toEngineeringString();
  return b.stripTrailingZeros().toPlainString();
 }
 boolean eat(char ch){if(p<s.length()&&s.charAt(p)==ch){p++;return true;}return false;}
 BigDecimal sum(){BigDecimal v=product();while(p<s.length()){if(eat('+'))v=v.add(product(),MC);else if(eat('-'))v=v.subtract(product(),MC);else break;}return v;}
 BigDecimal product(){BigDecimal v=number();while(p<s.length()){if(eat('*'))v=v.multiply(number(),MC);else if(eat('/'))v=v.divide(number(),MC);else break;}return v;}
 BigDecimal number(){boolean neg=eat('-');eat('+');int from=p;while(p<s.length()&&(Character.isDigit(s.charAt(p))||s.charAt(p)=='.'))p++;if(from==p)throw new IllegalArgumentException("Number expected");BigDecimal v=new BigDecimal(s.substring(from,p),MC);if(eat('%'))v=v.movePointLeft(2);return neg?v.negate():v;}
}
