package io.kyrenaios.shixian

/** English region names to the postal codes that atlas.json uses. Only needed by the keyless geocoder. */
object RegionCodes {
    private val names = mapOf(
        "US" to mapOf(
            "Alabama" to "AL", "Alaska" to "AK", "Arizona" to "AZ",
            "Arkansas" to "AR", "California" to "CA", "Colorado" to "CO",
            "Connecticut" to "CT", "Delaware" to "DE", "District of Columbia" to "DC",
            "Washington D.C." to "DC", "Florida" to "FL", "Georgia" to "GA",
            "Hawaii" to "HI", "Idaho" to "ID", "Illinois" to "IL",
            "Indiana" to "IN", "Iowa" to "IA", "Kansas" to "KS",
            "Kentucky" to "KY", "Louisiana" to "LA", "Maine" to "ME",
            "Maryland" to "MD", "Massachusetts" to "MA", "Michigan" to "MI",
            "Minnesota" to "MN", "Mississippi" to "MS", "Missouri" to "MO",
            "Montana" to "MT", "Nebraska" to "NE", "Nevada" to "NV",
            "New Hampshire" to "NH", "New Jersey" to "NJ", "New Mexico" to "NM",
            "New York" to "NY", "North Carolina" to "NC", "North Dakota" to "ND",
            "Ohio" to "OH", "Oklahoma" to "OK", "Oregon" to "OR",
            "Pennsylvania" to "PA", "Rhode Island" to "RI", "South Carolina" to "SC",
            "South Dakota" to "SD", "Tennessee" to "TN", "Texas" to "TX",
            "Utah" to "UT", "Vermont" to "VT", "Virginia" to "VA",
            "Washington" to "WA", "West Virginia" to "WV", "Wisconsin" to "WI",
            "Wyoming" to "WY", "Puerto Rico" to "PR", "Guam" to "GU",
            "American Samoa" to "AS",
        ),
        "IN" to mapOf(
            "Chhattisgarh" to "CG", "Madhya Pradesh" to "MP", "Uttar Pradesh" to "UP",
            "Uttarakhand" to "UK", "Bihar" to "BR", "Delhi" to "DL",
            "Jharkhand" to "JH", "Odisha" to "OD", "West Bengal" to "WB",
            "Arunachal Pradesh" to "AR", "Assam" to "AS", "Manipur" to "MN",
            "Meghalaya" to "ML", "Mizoram" to "MZ", "Nagaland" to "NL",
            "Sikkim" to "SK", "Tripura" to "TR", "Haryana" to "HR",
            "Himachal Pradesh" to "HP", "Punjab" to "PB", "Rajasthan" to "RJ",
            "Chandigarh" to "CH", "Jammu and Kashmir" to "JK", "Ladakh" to "LA",
            "Andhra Pradesh" to "AP", "Karnataka" to "KA", "Kerala" to "KL",
            "Tamil Nadu" to "TN", "Telangana" to "TS", "Lakshadweep" to "LD",
            "Puducherry" to "PY", "Goa" to "GA", "Gujarat" to "GJ",
            "Maharashtra" to "MH", "Dadra and Nagar Haveli and Daman and Diu" to "DH", "Andaman and Nicobar Islands" to "AN",
        ),
        "CA" to mapOf(
            "Quebec" to "QC",
        ),
        "NL" to mapOf(
            "North Holland" to "NH", "Noord-Holland" to "NH",
        ),
    )
    val COUNTRIES = names.keys
    fun find(country: String, region: String?) = names[country]?.get(region?.replace("Washington, D.C.", "Washington D.C."))
}
