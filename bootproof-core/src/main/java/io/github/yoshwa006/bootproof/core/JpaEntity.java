package io.github.yoshwa006.bootproof.core;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A JPA entity and the columns its fields use.
 *
 * <p>Names may differ from the database in case and underscores. {@link Table#column} allows for that.
 */
public record JpaEntity(String className, String tableName, Path file, int line, List<Field> fields) {

    /** A field stored in a column. The file can be a parent class. */
    public record Field(String name, String columnName, Path file, int line) {}

    private static final Set<String> NOT_ONE_COLUMN = Set.of(
            "Transient", "OneToMany", "ManyToMany", "ElementCollection", "Embedded", "EmbeddedId", "Formula",
            "JoinFormula", "JoinColumns", "Any", "JoinTable");

    private record Declared(JavaSource source, ClassOrInterfaceDeclaration type) {}

    public JpaEntity {
        fields = List.copyOf(fields);
    }

    /** Finds every entity whose table can be worked out with confidence. */
    public static List<JpaEntity> findAll(List<JavaSource> sources) {
        Map<String, Declared> classes = new HashMap<>();
        Set<String> repeated = new HashSet<>();
        for (JavaSource source : sources) {
            for (ClassOrInterfaceDeclaration type : source.unit().findAll(ClassOrInterfaceDeclaration.class)) {
                if (classes.put(type.getNameAsString(), new Declared(source, type)) != null) {
                    repeated.add(type.getNameAsString());
                }
            }
        }
        repeated.forEach(classes::remove); // The parent of a class can't be told apart by name alone.

        List<JpaEntity> entities = new ArrayList<>();
        for (JavaSource source : sources) {
            if (isJpa(source, "Entity")) {
                for (ClassOrInterfaceDeclaration type : source.unit().findAll(ClassOrInterfaceDeclaration.class)) {
                    read(new Declared(source, type), classes).ifPresent(entities::add);
                }
            }
        }
        return entities;
    }

    private static Optional<JpaEntity> read(Declared entity, Map<String, Declared> classes) {
        ClassOrInterfaceDeclaration type = entity.type();
        if (!type.isAnnotationPresent("Entity")
                || type.getMethods().stream().anyMatch(method -> method.isAnnotationPresent("Id"))) {
            return Optional.empty();
        }
        Optional<String> table = nameIn(type, "Entity", type.getNameAsString())
                .flatMap(entityName -> nameIn(type, "Table", entityName));
        List<Field> fields = new ArrayList<>(fields(entity));
        Declared current = entity;
        Set<String> seen = new HashSet<>();
        while (!current.type().getExtendedTypes().isEmpty()) {
            String parentName = current.type().getExtendedTypes(0).getNameAsString();
            Declared parent = classes.get(parentName);
            if (parent == null || !seen.add(parentName)) {
                break;
            }
            if (parent.type().isAnnotationPresent("Entity")) {
                return Optional.empty(); // The fields may live in the parent's table.
            }
            if (parent.type().isAnnotationPresent("MappedSuperclass")) {
                fields.addAll(fields(parent));
            }
            current = parent;
        }
        return table.map(name -> new JpaEntity(
                type.getNameAsString(), name, entity.source().file(), line(type.getName()), fields));
    }

    private static List<Field> fields(Declared declared) {
        List<Field> fields = new ArrayList<>();
        for (FieldDeclaration field : declared.type().getFields()) {
            if (field.isStatic() || field.isTransient()
                    || field.getAnnotations().stream()
                            .anyMatch(annotation -> NOT_ONE_COLUMN.contains(annotation.getName().getIdentifier()))) {
                continue;
            }
            boolean relationship = field.isAnnotationPresent("ManyToOne") || field.isAnnotationPresent("OneToOne");
            if (relationship && field.getAnnotations().stream().anyMatch(a -> value(a, "mappedBy").isPresent())) {
                continue;
            }
            for (VariableDeclarator variable : field.getVariables()) {
                String name = variable.getNameAsString();
                Optional<String> column = relationship
                        ? nameIn(field, "JoinColumn", name + "_id")
                        : nameIn(field, "Column", name);
                column.ifPresent(columnName ->
                        fields.add(new Field(name, columnName, declared.source().file(), line(variable))));
            }
        }
        return fields;
    }

    /**
     * The name set in an annotation, or the given default. Empty when it is set to something other than plain text,
     * such as a constant, because then the real name is unknown.
     */
    private static Optional<String> nameIn(NodeWithAnnotations<?> node, String annotationName, String defaultName) {
        Optional<Expression> name = node.getAnnotationByName(annotationName).flatMap(a -> value(a, "name"));
        if (name.isEmpty()) {
            return Optional.of(defaultName);
        }
        return name.filter(StringLiteralExpr.class::isInstance)
                .map(value -> ((StringLiteralExpr) value).getValue())
                .map(value -> value.isEmpty() ? defaultName : value);
    }

    private static Optional<Expression> value(AnnotationExpr annotation, String key) {
        return annotation instanceof NormalAnnotationExpr normal
                ? normal.getPairs().stream()
                        .filter(pair -> pair.getNameAsString().equals(key))
                        .map(MemberValuePair::getValue)
                        .findFirst()
                : Optional.empty();
    }

    private static boolean isJpa(JavaSource source, String annotation) {
        return source.imports("jakarta.persistence." + annotation) || source.imports("javax.persistence." + annotation);
    }

    private static int line(Node node) {
        return node.getBegin().map(position -> position.line).orElse(1);
    }
}
