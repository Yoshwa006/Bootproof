package io.github.yoshwa006.bootproof.core;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import java.nio.file.Path;

/** One parsed Java file. The path is relative to the project folder. */
public record JavaSource(Path file, CompilationUnit unit) {

    /** True if the file imports this class, directly or with a wildcard. */
    public boolean imports(String className) {
        String packageName = className.substring(0, className.lastIndexOf('.'));
        for (ImportDeclaration declaration : unit.getImports()) {
            if (declaration.isStatic()) {
                continue;
            }
            String expected = declaration.isAsterisk() ? packageName : className;
            if (declaration.getNameAsString().equals(expected)) {
                return true;
            }
        }
        return false;
    }
}
