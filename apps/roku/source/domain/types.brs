' ANALO domain: value type helpers.
'
' type() reports a boxed value by its object name ("roString", "roInt", ...) and the BrightScript runtimes are not
' consistent about when a value is boxed (for example after ParseJson or when read from an associative array).
' These helpers accept both spellings, so the rules behave the same whichever form a caller passes.

function Analo_Type_isString(value as dynamic) as boolean
    t = type(value)
    return t = "String" or t = "roString"
end function

function Analo_Type_isNumber(value as dynamic) as boolean
    t = type(value)
    return t = "Integer" or t = "roInt" or t = "roInteger" or t = "LongInteger" or t = "roLongInteger" or t = "Float" or t = "roFloat" or t = "Double" or t = "roDouble"
end function

function Analo_Type_isBoolean(value as dynamic) as boolean
    t = type(value)
    return t = "Boolean" or t = "roBoolean"
end function

function Analo_Type_isArray(value as dynamic) as boolean
    return type(value) = "roArray"
end function

function Analo_Type_isMap(value as dynamic) as boolean
    return type(value) = "roAssociativeArray"
end function
