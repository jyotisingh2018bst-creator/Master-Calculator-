package com.example;
import java.util.Arrays;
public class CryptoTest {
 public static void main(String[] args)throws Exception{
  if(!Calculator.calculate("2+3×4").equals("14"))throw new AssertionError("precedence");
  if(!Calculator.calculate("50%+1").equals("1.5"))throw new AssertionError("percentage");
  try{Calculator.calculate("5÷0");throw new AssertionError("zero");}catch(ArithmeticException expected){}
  byte[] key=VaultCrypto.random(32),data="photo bytes".getBytes(),salt=VaultCrypto.random(16);
  String wrapped=VaultCrypto.wrap("my-test-password-123".toCharArray(),salt,key,"password");
  byte[] restored=VaultCrypto.unwrap("my-test-password-123".toCharArray(),salt,wrapped,"password");
  if(!Arrays.equals(key,restored))throw new AssertionError("key recovery");
  byte[] encrypted=VaultCrypto.seal(key,data,"file");
  if(!Arrays.equals(data,VaultCrypto.open(restored,encrypted,"file")))throw new AssertionError("decrypt");
  try{VaultCrypto.unwrap("wrong-password".toCharArray(),salt,wrapped,"password");throw new AssertionError("wrong password accepted");}catch(javax.crypto.AEADBadTagException expected){}
  encrypted[encrypted.length-1]^=1;
  try{VaultCrypto.open(key,encrypted,"file");throw new AssertionError("tamper accepted");}catch(javax.crypto.AEADBadTagException expected){}
  String rotated=VaultCrypto.wrap("new-password-456".toCharArray(),salt,key,"password");
  if(!Arrays.equals(key,VaultCrypto.unwrap("new-password-456".toCharArray(),salt,rotated,"password")))throw new AssertionError("rotation");
  System.out.println("PASS: calculation, key wrapping, recovery, wrong password, tamper rejection, password rotation.");
 }
}
