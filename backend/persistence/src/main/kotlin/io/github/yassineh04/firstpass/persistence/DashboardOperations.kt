package io.github.yassineh04.firstpass.persistence

import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException

// Table operations only the dashboard needs, kept out of FirstPassTable so that it stays small.

/**
 * The items of GSI1 under [gsi1pk] and [gsi1sk]. A global secondary index only offers eventually
 * consistent reads: an item written a moment ago may not be there yet.
 */
internal fun FirstPassTable.queryGsi1(
    gsi1pk: String,
    gsi1sk: String,
): List<Item> =
    client
        .queryPaginator {
            it
                .tableName(name)
                .indexName(FirstPassTable.GSI1)
                .keyConditionExpression("#gsi1pk = :gsi1pk AND #gsi1sk = :gsi1sk")
                .expressionAttributeNames(mapOf("#gsi1pk" to Attr.GSI1_PK, "#gsi1sk" to Attr.GSI1_SK))
                .expressionAttributeValues(mapOf(":gsi1pk" to Values.s(gsi1pk), ":gsi1sk" to Values.s(gsi1sk)))
        }.items()
        .toList()

/**
 * Sets [attributes] on the item of [key] in one UpdateItem, only if the item exists: false when it
 * does not, and nothing is created.
 */
internal fun FirstPassTable.updateIfPresent(
    key: Item,
    attributes: Map<String, AttributeValue>,
): Boolean {
    val names = mutableMapOf("#pk" to Attr.PK)
    val values = mutableMapOf<String, AttributeValue>()
    val assignments =
        attributes.entries.mapIndexed { index, (attribute, value) ->
            names["#a$index"] = attribute
            values[":v$index"] = value
            "#a$index = :v$index"
        }
    return try {
        client.updateItem {
            it
                .tableName(name)
                .key(key)
                .updateExpression("SET " + assignments.joinToString(", "))
                .conditionExpression("attribute_exists(#pk)")
                .expressionAttributeNames(names)
                .expressionAttributeValues(values)
        }
        true
    } catch (_: ConditionalCheckFailedException) {
        false
    }
}
