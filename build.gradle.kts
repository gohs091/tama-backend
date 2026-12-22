plugins {
	java
	id("org.springframework.boot") version "3.5.0"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.tamagochi"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(17)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-web")
	implementation("org.springframework.boot:spring-boot-starter-websocket")
	implementation("org.springframework.boot:spring-boot-starter-webflux")
	implementation("org.springframework.boot:spring-boot-starter-data-redis")
	implementation(platform("software.amazon.awssdk:bom:2.29.52")) // 끄적이 그림 S3 저장 (EC2 역할 권한 사용)
	implementation("software.amazon.awssdk:s3")
	compileOnly("org.projectlombok:lombok")
	runtimeOnly("com.mysql:mysql-connector-j")
	testRuntimeOnly("com.h2database:h2")
	developmentOnly("com.h2database:h2") // 로컬 개발(localdev 프로필)용 메모리 DB. 운영 jar에는 들어가지 않는다
	annotationProcessor("org.projectlombok:lombok")
	testImplementation("org.springframework.boot:spring-boot-starter-test")
	testCompileOnly("org.projectlombok:lombok")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testAnnotationProcessor("org.projectlombok:lombok")
}

abstract class CheckNoComments : DefaultTask() {

	@get:InputFiles
	@get:PathSensitive(PathSensitivity.RELATIVE)
	abstract val sources: ConfigurableFileCollection

	@get:Internal
	abstract val baseDirectory: DirectoryProperty

	@get:OutputFile
	abstract val report: RegularFileProperty

	@TaskAction
	fun check() {
		val base = baseDirectory.get().asFile
		val found = sources.files.sorted().flatMap { file ->
			commentLines(file.readText()).map { line -> "${file.relativeTo(base).invariantSeparatorsPath}:$line" }
		}
		report.get().asFile.writeText(found.joinToString("\n"))
		if (found.isNotEmpty()) {
			throw GradleException("Java 소스에 주석이 ${found.size}개 있습니다. 지워 주세요.\n" + found.joinToString("\n"))
		}
	}

	private fun commentLines(text: String): List<Int> {
		val lines = mutableListOf<Int>()
		var line = 1
		var at = 0
		while (at < text.length) {
			val end = when {
				text.startsWith("//", at) -> {
					lines += line
					text.indexOf('\n', at).let { if (it < 0) text.length else it }
				}
				text.startsWith("/*", at) -> {
					lines += line
					text.indexOf("*/", at + 2).let { if (it < 0) text.length else it + 2 }
				}
				text.startsWith("\"\"\"", at) -> literalEnd(text, at + 3, "\"\"\"")
				text[at] == '"' -> literalEnd(text, at + 1, "\"")
				text[at] == '\'' -> literalEnd(text, at + 1, "'")
				else -> at + 1
			}
			line += (at until end).count { text[it] == '\n' }
			at = end
		}
		return lines
	}

	private fun literalEnd(text: String, from: Int, quote: String): Int {
		var at = from
		while (at < text.length && !text.startsWith(quote, at)) {
			at += if (text[at] == '\\') 2 else 1
		}
		return minOf(at + quote.length, text.length)
	}
}

val checkNoComments by tasks.registering(CheckNoComments::class) {
	group = "verification"
	description = "src/main/java 와 src/test/java 에 주석이 있으면 실패한다"
	sources.from(fileTree("src/main/java") { include("**/*.java") }, fileTree("src/test/java") { include("**/*.java") })
	baseDirectory.set(layout.projectDirectory)
	report.set(layout.buildDirectory.file("reports/no-comments/comments.txt"))
}

tasks.named("check") {
	dependsOn(checkNoComments)
}

tasks.withType<Test> {
	// 테스트 JVM 기본 힙(512MB)이 스프링 문맥 캐시(문맥 20여 개 × 저장소 메타데이터)로 가득 차 OOM 이 나서 늘린다 (2026-12-02, 드래프트 표 둘을 더하며)
	// 스프링 테스트 문맥은 32개까지만 살아 있다 (기본값). 설정이 다른 @SpringBootTest 를 하나 더 만들면 가장 오래 안 쓴 문맥이 닫히면서
	// 모두가 같이 쓰는 메모리 DB(create-drop)를 통째로 비워 엉뚱한 테스트가 "Table not found" 로 깨진다 (2026-12-04, 침공 테스트를 더하다 겪음).
	// 새 테스트는 이미 있는 문맥(같은 애너테이션 · 같은 @MockitoBean)을 쓰고, 꼭 필요하면 전체 테스트를 돌려 확인한다
	maxHeapSize = "1g"
	useJUnitPlatform()
	dependsOn(checkNoComments)
}
