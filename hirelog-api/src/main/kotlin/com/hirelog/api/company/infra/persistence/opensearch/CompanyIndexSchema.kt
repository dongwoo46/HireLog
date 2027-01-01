package com.hirelog.api.company.infra.persistence.opensearch

import com.hirelog.api.company.application.port.CompanyDocument
import org.opensearch.client.opensearch._types.analysis.Analyzer
import org.opensearch.client.opensearch._types.analysis.Tokenizer
import org.opensearch.client.opensearch._types.mapping.Property
import org.opensearch.client.opensearch._types.mapping.TypeMapping
import org.opensearch.client.opensearch.indices.CreateIndexRequest
import org.opensearch.client.opensearch.indices.IndexSettings

internal const val COMPANY_INDEX = "company_profile"

internal object CompanyFields {
    const val ID = "id"
    const val SORT_NAME = "sortName"
    const val NAME_KEYS = "nameKeys"
    const val INDUSTRY = "industry"
    const val TEXT = "text"
    const val EMPLOYEES = "employees"
    const val SALES = "sales"
    const val SALARY = "salary"
}

private const val BIGRAM = "bigram"
private const val GRAM = 2

// 한글 분석 플러그인 없이 소개글의 일부 낱말을 찾으려고 내장 2글자 분석기 사용
private fun settings(): IndexSettings =
    IndexSettings
        .Builder()
        .numberOfShards("1")
        .numberOfReplicas("0")
        .analysis { analysis ->
            analysis
                .tokenizer(
                    BIGRAM,
                    Tokenizer.of { t ->
                        t.definition { d -> d.ngram { it.minGram(GRAM).maxGram(GRAM).tokenChars(emptyList()) } }
                    },
                ).analyzer(BIGRAM, Analyzer.of { a -> a.custom { it.tokenizer(BIGRAM).filter("lowercase") } })
        }.build()

private fun mappings(): TypeMapping {
    val long = Property.of { p -> p.long_ { it } }
    val keyword = Property.of { p -> p.keyword { it } }
    return TypeMapping
        .Builder()
        .properties(CompanyFields.ID, long)
        .properties(CompanyFields.SORT_NAME, keyword)
        .properties(CompanyFields.NAME_KEYS, keyword)
        .properties(CompanyFields.INDUSTRY, keyword)
        .properties(CompanyFields.TEXT, Property.of { p -> p.text { it.analyzer(BIGRAM) } })
        .properties(CompanyFields.EMPLOYEES, long)
        .properties(CompanyFields.SALES, long)
        .properties(CompanyFields.SALARY, long)
        .build()
}

internal fun createCompanyIndexRequest(): CreateIndexRequest =
    CreateIndexRequest
        .Builder()
        .index(COMPANY_INDEX)
        .settings(settings())
        .mappings(mappings())
        .build()

internal fun CompanyDocument.toSource(): Map<String, Any?> =
    mapOf(
        CompanyFields.ID to id,
        CompanyFields.SORT_NAME to companyNameKey(name),
        CompanyFields.NAME_KEYS to (listOf(name) + aliases).map(::companyNameKey).filter(String::isNotEmpty).distinct(),
        CompanyFields.INDUSTRY to industry,
        CompanyFields.TEXT to listOfNotNull(industry) + texts,
        CompanyFields.EMPLOYEES to employees,
        CompanyFields.SALES to sales,
        CompanyFields.SALARY to salary,
    )
