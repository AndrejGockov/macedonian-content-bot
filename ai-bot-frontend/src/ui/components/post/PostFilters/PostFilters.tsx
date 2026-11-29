import { Box, MenuItem, Slider, TextField, Typography } from '@mui/material';
import type { PostFilter } from '../../../../api/types/post.ts';

interface PostFiltersProps {
    filter: PostFilter;
    onChange: (filter: PostFilter) => void;
}

/**
 * TODO(student): Implement the filter bar for the content browser: session,
 * minimum Macedonian confidence (slider), donated yes/no, and a free-text
 * search over the content. Call onChange with the updated filter.
 */
const PostFilters = ({ filter, onChange }: PostFiltersProps) => {
    return (
        <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', mb: 2, flexWrap: 'wrap' }}>
            <TextField
                label='Search content'
                size='small'
                value={filter.search ?? ''}
                onChange={(e) => onChange({ ...filter, search: e.target.value || undefined })}
            />
            <TextField
                select
                label='Donated?'
                size='small'
                sx={{ minWidth: 140 }}
                value={filter.donated === undefined ? '' : String(filter.donated)}
                onChange={(e) => onChange({
                    ...filter,
                    donated: e.target.value === '' ? undefined : e.target.value === 'true'
                })}
            >
                <MenuItem value=''>Any</MenuItem>
                <MenuItem value='true'>Donated</MenuItem>
                <MenuItem value='false'>Not donated</MenuItem>
            </TextField>
            <Box sx={{ width: 220 }}>
                <Typography variant='caption' color='text.secondary'>
                    Min. Macedonian confidence: {(filter.minMacedonianConfidence ?? 0).toFixed(2)}
                </Typography>
                <Slider
                    size='small'
                    min={0}
                    max={1}
                    step={0.05}
                    value={filter.minMacedonianConfidence ?? 0}
                    onChange={(_, value) => onChange({ ...filter, minMacedonianConfidence: value as number })}
                />
            </Box>
        </Box>
    );
};

export default PostFilters;