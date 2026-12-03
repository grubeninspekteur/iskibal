package work.spell.iskibal.maven.plugin;

import java.io.File;
import java.io.IOException;
import java.math.MathContext;
import java.math.RoundingMode;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

import work.spell.iskibal.asciidoc.AsciiDocParser;
import work.spell.iskibal.compiler.common.api.AnalysisResult;
import work.spell.iskibal.compiler.common.api.SemanticAnalyzer;
import work.spell.iskibal.compiler.java.api.CompilationResult;
import work.spell.iskibal.compiler.java.api.JavaCompiler;
import work.spell.iskibal.compiler.java.api.JavaCompilerOptions;
import work.spell.iskibal.model.RuleModule;
import work.spell.iskibal.parser.api.ParseOptions;
import work.spell.iskibal.parser.api.ParseResult;
import work.spell.iskibal.parser.api.Parser;

/// Maven plugin goal that compiles Iskara rule sources to Java source files.
///
/// Rule sources are `.iskara` files (pure Iskara) or `.adoc` files (AsciiDoc
/// with embedded Iskara). The generated Java source is written to the output
/// directory and registered as a compile source root so Maven picks it up
/// automatically.
///
/// Each source file produces one Java class whose name is derived from the
/// filename in PascalCase (e.g. `discount_rules.iskara` → `DiscountRules`).
@Mojo(name = "generate", defaultPhase = LifecyclePhase.GENERATE_SOURCES, requiresProject = true, threadSafe = false, requiresDependencyResolution = ResolutionScope.COMPILE)
public class GenerateRulesMojo extends AbstractMojo {

    /// Directory to scan for rule source files.
    @Parameter(defaultValue = "${project.basedir}/src/main/iskibal", property = "iskibal.sourceDirectory")
    private File sourceDirectory;

    /// Directory where generated Java source files are written.
    @Parameter(defaultValue = "${project.build.directory}/generated-sources/iskibal", property = "iskibal.outputDirectory")
    private File outputDirectory;

    /// Java package name for generated classes. Defaults to the unnamed package.
    @Parameter(defaultValue = "", property = "iskibal.packageName")
    private String packageName;

    /// Whether to generate null safety checks for navigation expressions.
    @Parameter(defaultValue = "true", property = "iskibal.generateNullChecks")
    private boolean generateNullChecks;

    /// Whether to generate a `RuleListener` field and inject listener call sites so
    /// rule firing can be observed at runtime. When enabled, the generated class
    /// constructor gains a `RuleListener` parameter as its last argument.
    @Parameter(defaultValue = "false", property = "iskibal.diagnostics")
    private boolean diagnostics;

    /// Number of significant digits kept when dividing or multiplying numbers in
    /// rules. `0` means unlimited precision, in which case a division without an
    /// exact decimal result (such as `1 / 3`) fails at runtime.
    @Parameter(defaultValue = "34", property = "iskibal.decimalPrecision")
    private int decimalPrecision;

    /// Rounding mode applied when a division or multiplication result exceeds
    /// [#decimalPrecision]. One of the [RoundingMode] constants, e.g. `HALF_UP`.
    @Parameter(defaultValue = "HALF_EVEN", property = "iskibal.roundingMode")
    private RoundingMode roundingMode;

    /// Whether to resolve the Java types used in rules (JDK classes and classes of
    /// the project's compile dependencies) during code generation. This enables
    /// calling Java methods and constructors with numeric parameters, picks the
    /// right overloads and accessors, and is required for Java APIs such as
    /// `LocalDate of: 2024 month: 1 day: 31`. Classes of the project itself are not
    /// compiled yet when rules are generated and are therefore not resolved.
    @Parameter(defaultValue = "true", property = "iskibal.resolveTypes")
    private boolean resolveTypes;

    /// Whether to skip execution of this goal.
    @Parameter(defaultValue = "false", property = "iskibal.skip")
    private boolean skip;

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    private MathContext mathContext() throws MojoExecutionException {
        if (decimalPrecision < 0) {
            throw new MojoExecutionException("decimalPrecision must not be negative, but was " + decimalPrecision);
        }
        return new MathContext(decimalPrecision, roundingMode);
    }

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("Iskibal code generation skipped.");
            return;
        }

        if (!sourceDirectory.exists()) {
            getLog().debug("Iskibal source directory does not exist, skipping: " + sourceDirectory);
            return;
        }

        List<Path> sourceFiles = collectSourceFiles();

        if (sourceFiles.isEmpty()) {
            getLog().info("No .iskara or .adoc files found in " + sourceDirectory);
            return;
        }

        outputDirectory.mkdirs();

        Parser parser = Parser.load();
        SemanticAnalyzer analyzer = SemanticAnalyzer.load();
        JavaCompiler compiler = JavaCompiler.load();

        try (AsciiDocParser adocParser = new AsciiDocParser();
                URLClassLoader typeClassLoader = createTypeClassLoader()) {
            for (Path sourceFile : sourceFiles) {
                processFile(sourceFile, parser, analyzer, compiler, adocParser, resolveTypes ? typeClassLoader : null);
            }
        } catch (IOException e) {
            throw new MojoExecutionException("Failed to close type class loader", e);
        }

        project.addCompileSourceRoot(outputDirectory.getAbsolutePath());
        getLog().info("Added compile source root: " + outputDirectory);
    }

    /// Creates a class loader over the project's compile dependencies, isolated
    /// from the plugin's own classes. The project's output directory is excluded:
    /// it is not compiled yet, and stale classes from a previous build would make
    /// the generated code depend on whether the build was cleaned.
    private URLClassLoader createTypeClassLoader() throws MojoExecutionException {
        List<URL> urls = new ArrayList<>();
        try {
            String outputDirectory = project.getBuild().getOutputDirectory();
            for (String element : project.getCompileClasspathElements()) {
                if (!Path.of(element).equals(Path.of(outputDirectory))) {
                    urls.add(Path.of(element).toUri().toURL());
                }
            }
        } catch (DependencyResolutionRequiredException | MalformedURLException e) {
            throw new MojoExecutionException("Failed to resolve the compile classpath", e);
        }
        return new URLClassLoader("iskibal-types", urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
    }

    private List<Path> collectSourceFiles() throws MojoExecutionException {
        try (Stream<Path> paths = Files.walk(sourceDirectory.toPath())) {
            return paths.filter(Files::isRegularFile).filter(p -> {
                String name = p.getFileName().toString();
                return name.endsWith(".iskara") || name.endsWith(".adoc");
            }).toList();
        } catch (IOException e) {
            throw new MojoExecutionException("Failed to scan source directory: " + sourceDirectory, e);
        }
    }

    private void processFile(Path sourceFile, Parser parser, SemanticAnalyzer analyzer, JavaCompiler compiler,
            AsciiDocParser adocParser, ClassLoader typeClassLoader)
            throws MojoExecutionException, MojoFailureException {
        String fileName = sourceFile.getFileName().toString();
        boolean isAsciiDoc = fileName.endsWith(".adoc");
        getLog().info("Compiling rule source: " + sourceFile);

        // Parse
        RuleModule module;
        if (isAsciiDoc) {
            AsciiDocParser.ParseResult adocResult = adocParser.parseFile(sourceFile);
            if (!adocResult.isSuccess()) {
                throw new MojoFailureException(
                        "Parse errors in " + fileName + ":\n  " + formatErrors(adocResult.diagnostics()));
            }
            module = adocResult.module();
        } else {
            String content;
            try {
                content = Files.readString(sourceFile);
            } catch (IOException e) {
                throw new MojoExecutionException("Failed to read file: " + sourceFile, e);
            }
            ParseResult<RuleModule> parseResult = parser.parse(content, ParseOptions.iskara(fileName));
            if (!parseResult.isSuccess()) {
                throw new MojoFailureException(
                        "Parse errors in " + fileName + ":\n  " + formatErrors(parseResult.getDiagnostics()));
            }
            module = parseResult.getValue().orElseThrow();
        }

        // Semantic analysis
        AnalysisResult analysisResult = analyzer.analyze(module);
        if (!analysisResult.isSuccess()) {
            throw new MojoFailureException(
                    "Semantic errors in " + fileName + ":\n  " + formatErrors(analysisResult.getDiagnostics()));
        }

        // Code generation
        String className = deriveClassName(fileName);
        JavaCompilerOptions options = new JavaCompilerOptions(packageName, className, generateNullChecks,
                typeClassLoader, diagnostics, mathContext());
        CompilationResult codegenResult = compiler.compile(module, options);

        if (!codegenResult.isSuccess()) {
            String errors = String.join("\n  ", codegenResult.getErrors());
            throw new MojoFailureException("Code generation errors for " + fileName + ":\n  " + errors);
        }

        // Write generated files
        Map<String, String> generatedFiles = codegenResult.getSourceFiles().orElseThrow();
        for (Map.Entry<String, String> entry : generatedFiles.entrySet()) {
            File outputFile = new File(outputDirectory, entry.getKey());
            outputFile.getParentFile().mkdirs();
            try {
                Files.writeString(outputFile.toPath(), entry.getValue());
            } catch (IOException e) {
                throw new MojoExecutionException("Failed to write generated file: " + outputFile, e);
            }
            getLog().info("Generated: " + outputFile);
        }
    }

    private static String formatErrors(List<?> diagnostics) {
        return diagnostics.stream().map(Object::toString).collect(Collectors.joining("\n  "));
    }

    /// Derives a PascalCase Java class name from a source filename.
    ///
    /// Examples:
    /// - `discount_rules.iskara` → `DiscountRules`
    /// - `order-rules.adoc` → `OrderRules`
    /// - `pricing.iskara` → `Pricing`
    static String deriveClassName(String fileName) {
        int dotIdx = fileName.lastIndexOf('.');
        String base = dotIdx > 0 ? fileName.substring(0, dotIdx) : fileName;
        String[] parts = base.split("[_\\-\\.]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0)));
                if (part.length() > 1) {
                    sb.append(part.substring(1));
                }
            }
        }
        return sb.isEmpty() ? "GeneratedRules" : sb.toString();
    }
}
