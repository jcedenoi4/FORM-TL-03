# Ejecutar desde la raiz del repositorio con R 4.6 o posterior.
carpeta_datos <- "data/b1/20261211t191735-6d19f3"
carpeta_figuras <- "docs/figuras/b1"
csv_original <- file.path(carpeta_datos, "b1.csv")
hash_registrado <- scan(file.path(carpeta_datos, "SHA256SUMS"), what = "", quiet = TRUE)
if (!identical(hash_registrado, c(unname(tools::sha256sum(csv_original)), "b1.csv"))) {
  stop("El CSV original no coincide con el SHA-256 registrado.")
}

mediciones <- read.csv(csv_original, fileEncoding = "UTF-8")
variantes <- c("single", "multi")
nombres <- setNames(c("Una etapa", "Multietapa"), variantes)
columnas <- c("tamano_bytes", "build_sin_cache_s", "build_con_cache_s", "arranque_saludable_s")
if (!all(c(columnas, "variante", "repeticion", "estado_salud", "http_sin_token") %in% names(mediciones))) {
  stop("El CSV no contiene todas las columnas de B1.")
}
repeticiones <- table(mediciones$variante, mediciones$repeticion)
if (!identical(rownames(repeticiones), sort(variantes)) ||
    !identical(colnames(repeticiones), as.character(1:3)) || any(repeticiones != 1L) ||
    !isTRUE(all(mediciones$estado_salud == "healthy" & mediciones$http_sin_token == 401L)) ||
    !all(vapply(mediciones[columnas], function(x) {
      is.numeric(x) && all(is.finite(x) & x > 0)
    }, logical(1)))) {
  stop("Se esperan tres repeticiones completas y v\u00e1lidas por variante.")
}

mediciones$tamano_mb <- mediciones$tamano_bytes / 1e6
metricas <- c("tamano_mb", columnas[-1])
etiquetas <- c("Tama\u00f1o (MB)", "Construcci\u00f3n sin cach\u00e9 (s)",
               "Reconstrucci\u00f3n con cach\u00e9 (s)", "Arranque hasta healthy (s)")
grupos <- split(mediciones, mediciones$variante)[variantes]
calcular <- function(funcion) {
  vapply(grupos, function(grupo) vapply(grupo[metricas], funcion, numeric(1)), numeric(4))
}
medias <- calcular(mean)
desviaciones <- calcular(sd)
minimos <- calcular(min)
maximos <- calcular(max)
reduccion <- 100 * (medias[, "single"] - medias[, "multi"]) / medias[, "single"]
resumen <- data.frame(
  metrica = metricas, unidad = c("MB", "s", "s", "s"),
  n_single = nrow(grupos$single), n_multi = nrow(grupos$multi),
  media_single = medias[, "single"], de_single = desviaciones[, "single"],
  min_single = minimos[, "single"], max_single = maximos[, "single"],
  media_multi = medias[, "multi"], de_multi = desviaciones[, "multi"],
  min_multi = minimos[, "multi"], max_multi = maximos[, "multi"],
  reduccion_pct = reduccion
)
write.csv(resumen, file.path(carpeta_datos, "b1_resumen.csv"), row.names = FALSE)

dir.create(carpeta_figuras, recursive = TRUE, showWarnings = FALSE)
numero <- function(x) formatC(x, format = "f", digits = 2, decimal.mark = ",")
fila_tex <- function(...) paste0(paste(..., sep = " & "), " \\\\")
orden <- order(mediciones$repeticion, match(mediciones$variante, variantes))
filas_mediciones <- vapply(orden, function(i) {
  fila_tex(mediciones$repeticion[i], nombres[mediciones$variante[i]],
           numero(mediciones$tamano_mb[i]), numero(mediciones$build_sin_cache_s[i]),
           numero(mediciones$build_con_cache_s[i]), numero(mediciones$arranque_saludable_s[i]))
}, character(1))
filas_resumen <- vapply(seq_along(metricas), function(i) {
  decimales_de <- if (i == 1L) 6L else 2L
  sd_formateada <- formatC(desviaciones[i, ], format = "f", digits = decimales_de, decimal.mark = ",")
  valores <- paste0(numero(medias[i, ]), " $\\pm$ ", sd_formateada)
  fila_tex(etiquetas[i], valores[1], valores[2], paste0(numero(reduccion[i]), "\\%"))
}, character(1))
tablas <- c(
  "% Generado por analysis/b1/analizar_b1.R a partir de b1.csv.",
  "\\begin{table}[htbp]", "\\centering", "\\small",
  "\\caption{Mediciones de las dos im\u00e1genes por repetici\u00f3n. Tama\u00f1o en MB decimales y tiempos en segundos.}",
  "\\label{tab:b1-mediciones}", "\\begin{tabular}{clrrrr}", "\\hline",
  fila_tex("Rep.", "Variante", "Tama\u00f1o", "Sin cach\u00e9", "Con cach\u00e9", "Hasta healthy"),
  "\\hline", filas_mediciones, "\\hline", "\\end{tabular}", "\\end{table}", "",
  "\\begin{table}[htbp]", "\\centering", "\\small",
  "\\caption{Media y desviaci\u00f3n est\u00e1ndar muestral de tres repeticiones por variante. La reducci\u00f3n toma como referencia la imagen de una etapa.}",
  "\\label{tab:b1-resumen}", "\\begin{tabular}{lrrr}", "\\hline",
  fila_tex("M\u00e9trica", "Una etapa", "Multietapa", "Reducci\u00f3n"),
  "\\hline", filas_resumen, "\\hline", "\\end{tabular}", "\\end{table}"
)
writeLines(enc2utf8(tablas), file.path(carpeta_figuras, "tablas_b1.tex"), useBytes = TRUE)

colores <- c("#365C89", "#167A6E")
estilo <- function(margenes) {
  par(mar = margenes, family = "sans", col.axis = "#334155", col.lab = "#1E293B",
      fg = "#64748B", las = 1, cex.axis = 0.92, xaxs = "i", yaxs = "i")
}

png(file.path(carpeta_figuras, "b1-tamano-promedio.png"), width = 1500, height = 550,
    res = 210, type = "cairo", bg = "white")
estilo(c(4.2, 6.5, 0.7, 0.8))
tamanos <- medias[1, 2:1]
posiciones <- barplot(tamanos, horiz = TRUE, xlim = c(0, 435),
                     col = colores[2:1], border = NA, axes = FALSE,
                     names.arg = rev(nombres), xlab = "Tama\u00f1o medio (MB)")
axis(1, at = seq(0, 400, 100))
text(tamanos + 6, posiciones, numero(tamanos), adj = c(0, 0.5), col = "#1E293B", cex = 0.94)
invisible(dev.off())

png(file.path(carpeta_figuras, "b1-tiempos-promedio.png"), width = 1500, height = 795,
    res = 210, type = "cairo", bg = "white")
estilo(c(4.0, 4.6, 0.8, 0.8))
posiciones <- barplot(t(medias[-1, , drop = FALSE]), beside = TRUE, plot = FALSE)
plot.new()
plot.window(xlim = range(posiciones) + c(-0.8, 0.8), ylim = c(0, 105))
abline(h = seq(0, 100, 20), col = "#E2E8F0")
rect(posiciones - 0.43, 0, posiciones + 0.43, t(medias[-1, , drop = FALSE]),
     col = rep(colores, ncol(posiciones)), border = NA)
axis(2, at = seq(0, 100, 20))
axis(1, at = colMeans(posiciones), tick = FALSE, line = 0.4,
     labels = c("Sin cach\u00e9", "Con cach\u00e9", "Hasta healthy"))
mtext("Tiempo (s)", side = 2, line = 3, las = 0, col = "#1E293B")
for (i in seq_along(variantes)) {
  for (j in seq_len(ncol(posiciones))) {
    valores <- grupos[[i]][[metricas[j + 1]]]
    puntos <- posiciones[i, j] + c(-0.16, 0, 0.16)
    points(puntos, valores, pch = 21, bg = "white", col = "#1E293B", cex = 0.85)
    text(posiciones[i, j], max(valores) + 3.3, numero(medias[j + 1, i]), cex = 0.89,
         col = "#1E293B")
  }
}
legend("topright", legend = nombres, fill = colores, border = NA, bty = "n", horiz = TRUE,
       cex = 0.89, inset = c(0.018, 0.01))
invisible(dev.off())

print(resumen[, c("metrica", "media_single", "media_multi", "reduccion_pct")], row.names = FALSE)
