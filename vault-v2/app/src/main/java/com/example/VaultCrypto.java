package com.example;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

final class VaultCrypto {
 static final int ITERATIONS=600000;
 private static final SecureRandom RNG=new SecureRandom();
 static byte[] random(int n){ byte[] b=new byte[n]; RNG.nextBytes(b);return b; }
 static String b64(byte[] b){return Base64.getEncoder().encodeToString(b);}
 static byte[] un64(String s){return Base64.getDecoder().decode(s);}
 static byte[] passwordKey(char[] secret, byte[] salt) throws Exception {
  PBEKeySpec spec=new PBEKeySpec(secret,salt,ITERATIONS,256);
  try {return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
  finally {spec.clearPassword();}
 }
 static byte[] seal(byte[] key, byte[] data, String aad) throws Exception {
  byte[] iv=random(12);
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
  c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));
  c.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
  byte[] encrypted=c.doFinal(data);byte[] out=new byte[12+encrypted.length];
  System.arraycopy(iv,0,out,0,12);System.arraycopy(encrypted,0,out,12,encrypted.length);return out;
 }
 static byte[] open(byte[] key,byte[] data,String aad) throws Exception {
  if(data.length<28)throw new IllegalArgumentException("Invalid encrypted data");
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
  c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,data,0,12));
  c.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
  return c.doFinal(data,12,data.length-12);
 }
 static String wrap(char[] secret,byte[] salt,byte[] key,String aad) throws Exception {
  byte[] k=passwordKey(secret,salt);try{return b64(seal(k,key,aad));}finally{Arrays.fill(k,(byte)0);}
 }
 static byte[] unwrap(char[] secret,byte[] salt,String wrapped,String aad)throws Exception{
  byte[] k=passwordKey(secret,salt);try{byte[] result=open(k,un64(wrapped),aad);if(result.length!=32)throw new IllegalArgumentException("Invalid key");return result;}finally{Arrays.fill(k,(byte)0);}
 }
 static String pinHash(String pin,byte[] salt)throws Exception{
  byte[] k=passwordKey(pin.toCharArray(),salt);try{return b64(k);}finally{Arrays.fill(k,(byte)0);}
 }
 static boolean same(String a,String b){return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8),b.getBytes(StandardCharsets.UTF_8));}
}
