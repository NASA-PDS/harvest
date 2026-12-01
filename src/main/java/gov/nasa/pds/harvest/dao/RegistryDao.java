package gov.nasa.pds.harvest.dao;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import gov.nasa.pds.harvest.exception.InvalidPDS4ProductException;
import gov.nasa.pds.registry.common.Request;
import gov.nasa.pds.registry.common.Response;
import gov.nasa.pds.registry.common.RestClient;


/**
 * Elasticsearch "registry" index Data Access Object (DAO).
 * 
 * @author karpenko
 */
public class RegistryDao
{
    private final RestClient client;
    private final String indexName;
    private final boolean pretty;

    /**
     * Constructor
     * @param client Elasticsearch client
     * @param indexName Elasticsearch index name, e.g., "registry".
     */
    public RegistryDao(RestClient client, String indexName)
    {
        this(client, indexName, false);
    }
    
    
    /**
     * Constructor.
     * @param client Elasticsearch client
     * @param indexName Elasticsearch index name, e.g., "registry".
     * @param pretty Pretty-format Elasticsearch response JSON. Used for debugging.
     */
    public RegistryDao(RestClient client, String indexName, boolean pretty)
    {
        this.client = client;
        this.indexName = indexName;
        this.pretty = pretty;
    }

    
    /**
     * Check if product id (lidvid) exists in "registry" index in Elasticsearch.
     * @param id Product ID (lidvid)
     * @return true if product exists
     * @throws IOException if the registry cannot be reached
     * @throws InvalidPDS4ProductException if the registry cannot answer the check
     */
    public boolean idExists(String id) throws IOException, InvalidPDS4ProductException
    {
        List<String> ids = new ArrayList<>(1);
        ids.add(id);
        
        Collection<String> retIds = getNonExistingIds(ids);
        return retIds.isEmpty();
    }
    
    
    /**
     * Check if given product IDs (lidvids) exist in Elasticsearch "registry" 
     * collection. Return values that don't exist in Elasticsearch.
     * @param ids Search these IDs (lidvids) in Elasticsearch
     * @return a list of product IDs (lidvids) that don't exist in Elasticsearch "registry" collection.
     * @throws Exception Generic exception
     */
    public Set<String> getNonExistingIds(Collection<String> ids) throws IOException, InvalidPDS4ProductException
    {
        if(ids == null || ids.isEmpty()) return new HashSet<>();
        return searchIds(ids).nonExistingIds(ids);
    }


    private Response.Search searchIds(Collection<String> ids) throws IOException, InvalidPDS4ProductException
    {
      if(ids == null || ids.isEmpty()) throw new InvalidPDS4ProductException("Error reading bundle/collection references. " +
          "Verify the bundle/collection is valid prior to loading the data.");
                
        Request.Search req = client.createSearchRequest()
            .buildTheseIds(ids)
            .setIndex(this.indexName)
            .setPretty(pretty);
        Response.Search resp = client.performRequest(req);

        return resp;
    }
    
}
