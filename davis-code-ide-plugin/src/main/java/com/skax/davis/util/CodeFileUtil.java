package com.skax.davis.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class CodeFileUtil {

	private static final Logger logger = LoggerFactory.getLogger(CodeFileUtil.class);
	
	/**
	 * Get file extension from language tag (simple mapping + .source fallback)
	 */
	public static String getExtensionFromLanguage(String langType) {
		if (langType == null || langType.trim().isEmpty()) {
			logger.debug("No langType provided, using .source extension");
			return ".source";
		}

		String normalizedLanguage = langType.toLowerCase().trim();

		// Simple language to extension mapping
		switch (normalizedLanguage) {
			case "java": return ".java";
			case "python":
			case "py": return ".py";
			case "javascript":
			case "js": return ".js";
			case "typescript":
			case "ts": return ".ts";
			case "html": return ".html";
			case "css": return ".css";
			case "json": return ".json";
			case "xml": return ".xml";
			case "sql": return ".sql";
			case "shell":
			case "bash": return ".sh";
			case "yaml":
			case "yml": return ".yml";
			case "c": return ".c";
			case "cpp":
			case "c++": return ".cpp";
			case "go": return ".go";
			case "rust": return ".rs";
			case "php": return ".php";
			default:
				logger.debug("Unknown langType '{}', using .source extension", langType);
				return ".source";
		}
	}

	/**
	 * Infer file extension from code content (deprecated - keeping for backward compatibility)
	 */
	public static String inferFileExtension(String codeContent) {
		if (codeContent == null || codeContent.trim().isEmpty()) {
			return ".txt";
		}

		String content = codeContent.trim().toLowerCase();

		// Java
		if (content.contains("public class ") || content.contains("package ") ||
			content.contains("import java.") || content.contains("@override")) {
			return ".java";
		}

		// Python
		if (content.contains("def ") || content.contains("import ") ||
			content.contains("from ") || content.contains("__init__")) {
			return ".py";
		}

		// JavaScript/TypeScript
		if (content.contains("function ") || content.contains("const ") ||
			content.contains("let ") || content.contains("var ") ||
			content.contains("=>") || content.contains("console.log")) {
			if (content.contains("interface ") || content.contains("type ") ||
				content.contains(": string") || content.contains(": number")) {
				return ".ts";
			}
			return ".js";
		}

		// HTML
		if (content.contains("<html") || content.contains("<!doctype") ||
			content.contains("<div") || content.contains("<head")) {
			return ".html";
		}

		// CSS
		if (content.contains("{") && content.contains("}") &&
			(content.contains("color:") || content.contains("margin:") ||
			 content.contains("padding:") || content.contains("#") || content.contains("."))) {
			return ".css";
		}

		// JSON
		if (content.startsWith("{") && content.endsWith("}") ||
			content.startsWith("[") && content.endsWith("]")) {
			return ".json";
		}

		// XML
		if (content.contains("<?xml") || (content.contains("<") && content.contains("/>"))) {
			return ".xml";
		}

		// SQL
		if (content.contains("select ") || content.contains("insert ") ||
			content.contains("update ") || content.contains("create table")) {
			return ".sql";
		}

		// Shell script
		if (content.startsWith("#!/bin/bash") || content.startsWith("#!/bin/sh") ||
			content.contains("echo ") || content.contains("grep ")) {
			return ".sh";
		}

		// Default to .txt if no pattern matches
		return ".txt";
	}

	/**
	 * Extract class name from AI-generated Java code
	 */
	public static String extractClassNameFromCode(String code) {
		if (code == null || code.trim().isEmpty()) {
			return null;
		}

		// Regex: public class ClassName
		// Also handles: abstract class, final class, or just class
		Pattern pattern = Pattern.compile(
			"(?:public\\s+)?(?:abstract\\s+)?(?:final\\s+)?(?:class|interface|enum)\\s+(\\w+)"
		);
		Matcher matcher = pattern.matcher(code);
		if (matcher.find()) {
			String className = matcher.group(1);
			logger.debug("Extracted class name from code: {}", className);
			return className;
		}

		logger.debug("Could not extract class name from code");
		return null;
	}

	/**
	 * Extract package name from AI-generated Java code
	 */
	public static String extractPackageNameFromCode(String code) {
		if (code == null || code.trim().isEmpty()) {
			return null;
		}

		// Regex: package com.example.foo;
		Pattern pattern = Pattern.compile("package\\s+([\\w.]+)\\s*;");
		Matcher matcher = pattern.matcher(code);
		if (matcher.find()) {
			String packageName = matcher.group(1);
			logger.debug("Extracted package name from code: {}", packageName);
			return packageName;
		}

		logger.debug("Could not extract package name from code");
		return null;
	}
	
	
}
